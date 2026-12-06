package com.spring_boot.payment_ms.integration;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.idempotency.IdempotencyAspect;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Locale;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.BALANCE;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.REQUEST_ID;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentWireMockIntegrationTest extends IntegrationTestBase {

    private static final String LANGUAGE = Locale.ENGLISH.getLanguage();
    private static final String TRACEPARENT = "traceparent";
    private static final String TRACEPARENT_FORMAT = "00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}";

    @Value("${resilience4j.circuitbreaker.configs.account-ms.minimum-number-of-calls}")
    private int callsToOpenCircuit;

    @Value("${spring.cloud.openfeign.client.config.account-ms.read-timeout}")
    private int readTimeout;

    @Test
    void create_validRequest_returnsCreatedAndSendsUserTokenToAccountAndServiceTokenToDebit() throws Exception {
        String token = userToken(USER_ID);
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        MvcResult result = createPayment(Currency.AZN, token)
                .andExpect(status().isCreated())
                .andExpect(header().string(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID))
                .andExpect(jsonPath("$.accountId").value(ACCOUNT_ID))
                .andExpect(jsonPath("$.status").value(PaymentStatus.COMPLETED.name()))
                .andReturn();

        Payment saved = paymentRepository.findById(readId(result)).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getReference()).isNotNull();

        ACCOUNT_MS.verify(getRequestedFor(urlPathEqualTo(ACCOUNT_URL))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(token))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(REQUEST_ID))
                .withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo(LANGUAGE))
                .withHeader(TRACEPARENT, matching(TRACEPARENT_FORMAT)));
        ACCOUNT_MS.verify(postRequestedFor(urlPathEqualTo(DEBIT_URL))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(REQUEST_ID))
                .withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo(LANGUAGE))
                .withHeader(TRACEPARENT, matching(TRACEPARENT_FORMAT))
                .withRequestBody(equalToJson(debitJson(saved))));

        LoggedRequest debit = ACCOUNT_MS.findAll(postRequestedFor(urlPathEqualTo(DEBIT_URL))).get(0);
        assertThat(debit.getHeader(HttpHeaders.AUTHORIZATION)).isNotEqualTo(token);
        assertServiceToken(debit);

        String getTraceparent = ACCOUNT_MS.findAll(getRequestedFor(urlPathEqualTo(ACCOUNT_URL))).get(0).getHeader(TRACEPARENT);
        assertThat(debit.getHeader(TRACEPARENT).split("-")[1]).isEqualTo(getTraceparent.split("-")[1]);
    }

    @Test
    void create_noRequestIdHeader_forwardsGeneratedId() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        MvcResult result = postPayment(userToken(USER_ID), newKey(), paymentJson(Currency.AZN))
                .andExpect(status().isCreated())
                .andReturn();

        String generatedId = result.getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        ACCOUNT_MS.verify(getRequestedFor(urlPathEqualTo(ACCOUNT_URL))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(generatedId)));
        ACCOUNT_MS.verify(postRequestedFor(urlPathEqualTo(DEBIT_URL))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(generatedId)));
    }

    @Test
    void create_accountBlocked_returnsBadRequest() throws Exception {
        stubAccount(AccountStatus.BLOCKED, Currency.AZN);

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_ACTIVE.getCode()));

        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_currencyMismatch_returnsBadRequest() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);

        createPayment(Currency.USD, userToken(USER_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.CURRENCY_MISMATCH.getCode()));

        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_accountNotFound_returnsNotFoundWithRemoteMessage() throws Exception {
        stubAccountError(HttpStatus.NOT_FOUND, REMOTE_MESSAGE);

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));
    }

    @Test
    void create_accountMsRejectsToken_returnsUnauthorizedWithRemoteMessage() throws Exception {
        stubAccountError(HttpStatus.UNAUTHORIZED, REMOTE_MESSAGE);

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_UNAUTHORIZED.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));
    }

    @Test
    void create_otherUsersAccount_returnsForbiddenWithRemoteMessage() throws Exception {
        stubAccountError(HttpStatus.FORBIDDEN, REMOTE_MESSAGE);

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_FORBIDDEN.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));
    }

    @Test
    void create_accountMsServerError_returnsServiceUnavailable() throws Exception {
        stubAccountError(HttpStatus.INTERNAL_SERVER_ERROR, REMOTE_MESSAGE);

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_ERROR.getCode()));
    }

    @Test
    void create_connectionFails_returnsServiceUnavailable() throws Exception {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE.getCode()));
    }

    @Test
    void create_accountMsSlowerThanReadTimeout_returnsServiceUnavailable() throws Exception {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL))
                .willReturn(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE)).withFixedDelay(readTimeout * 2)));

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE.getCode()));
    }

    @Test
    void create_accountMsSlowButUnderReadTimeout_returnsCreated() throws Exception {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL))
                .willReturn(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE)).withFixedDelay(readTimeout / 2)));
        stubDebitOk();

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @MethodSource("debitRejections")
    void create_debitRejected_returnsErrorAndSavesFailed(HttpStatus debitStatus, ErrorCode errorCode) throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebit(errorResponse(debitStatus, REMOTE_MESSAGE));

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().is(errorCode.getStatus().value()))
                .andExpect(jsonPath("$.code").value(errorCode.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));

        assertThat(latestPayment().getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    static Stream<Arguments> debitRejections() {
        return Stream.of(
                Arguments.of(HttpStatus.BAD_REQUEST, ErrorCode.ACCOUNT_REQUEST_REJECTED),
                Arguments.of(HttpStatus.NOT_FOUND, ErrorCode.ACCOUNT_NOT_FOUND));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"UNAUTHORIZED", "FORBIDDEN", "CONFLICT", "UNPROCESSABLE_CONTENT", "TOO_MANY_REQUESTS", "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE"})
    void create_debitOutcomeUnknown_returnsAcceptedAndLeavesPending(HttpStatus debitStatus) throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebit(errorResponse(debitStatus, REMOTE_MESSAGE));

        MvcResult result = createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value(PaymentStatus.PENDING.name()))
                .andReturn();

        assertThat(paymentRepository.findById(readId(result)).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void create_debitSlowerThanReadTimeout_returnsAcceptedAndLeavesPending() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebit(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE)).withFixedDelay(readTimeout * 2));

        MvcResult result = createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value(PaymentStatus.PENDING.name()))
                .andReturn();

        assertThat(paymentRepository.findById(readId(result)).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void create_debitConnectionFails_returnsAcceptedAndLeavesPending() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebit(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));

        MvcResult result = createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isAccepted())
                .andReturn();

        assertThat(paymentRepository.findById(readId(result)).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void create_langParamWithoutHeader_sendsLanguageToAccountMs() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        mockMvc.perform(post(PAYMENTS_URL).param("lang", "ru")
                        .header(HttpHeaders.AUTHORIZATION, userToken(USER_ID))
                        .header(IdempotencyAspect.HEADER, newKey())
                        .contentType(MediaType.APPLICATION_JSON).content(paymentJson(Currency.AZN)))
                .andExpect(status().isCreated());

        ACCOUNT_MS.verify(getRequestedFor(urlPathEqualTo(ACCOUNT_URL)).withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo("ru")));
        ACCOUNT_MS.verify(postRequestedFor(urlPathEqualTo(DEBIT_URL)).withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo("ru")));
    }

    @Test
    void create_manyServerErrors_opensCircuit() throws Exception {
        stubAccountError(HttpStatus.INTERNAL_SERVER_ERROR, REMOTE_MESSAGE);

        for (int i = 0; i < callsToOpenCircuit; i++) {
            createPayment(Currency.AZN, userToken(USER_ID))
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_ERROR.getCode()));
        }

        createPayment(Currency.AZN, userToken(USER_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_CIRCUIT_OPEN.getCode()));

        ACCOUNT_MS.verify(callsToOpenCircuit, getRequestedFor(urlPathEqualTo(ACCOUNT_URL)));
        assertThat(circuitBreakerRegistry.find("AccountClientgetByAccountNumberString")).isPresent();
    }

    @Test
    void create_manyNotFoundErrors_keepsCircuitClosed() throws Exception {
        stubAccountError(HttpStatus.NOT_FOUND, REMOTE_MESSAGE);

        for (int i = 0; i <= callsToOpenCircuit; i++) {
            createPayment(Currency.AZN, userToken(USER_ID))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_FOUND.getCode()));
        }

        ACCOUNT_MS.verify(callsToOpenCircuit + 1, getRequestedFor(urlPathEqualTo(ACCOUNT_URL)));
    }

    @Test
    void create_manyDebitRejections_keepsDebitCircuitClosed() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebit(errorResponse(HttpStatus.BAD_REQUEST, REMOTE_MESSAGE));

        for (int i = 0; i <= callsToOpenCircuit; i++) {
            createPayment(Currency.AZN, userToken(USER_ID))
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_REQUEST_REJECTED.getCode()));
        }

        ACCOUNT_MS.verify(callsToOpenCircuit + 1, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
        assertThat(circuitBreakerRegistry.find("AccountClientdebitStringStringDebitRequest")).isPresent();
    }

    private ResultActions createPayment(Currency currency, String token) throws Exception {
        return mockMvc.perform(post(PAYMENTS_URL)
                .header(HttpHeaders.AUTHORIZATION, token)
                .header(IdempotencyAspect.HEADER, newKey())
                .header(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID)
                .header(HttpHeaders.ACCEPT_LANGUAGE, LANGUAGE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(paymentJson(currency)));
    }

    private Payment latestPayment() {
        return paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(1)).get(0);
    }
}
