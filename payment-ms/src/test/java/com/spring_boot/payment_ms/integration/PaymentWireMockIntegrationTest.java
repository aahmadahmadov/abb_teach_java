package com.spring_boot.payment_ms.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.http.Fault;
import com.jayway.jsonpath.JsonPath;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Locale;

import static com.github.tomakehurst.wiremock.client.WireMock.absent;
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
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.BALANCE;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.REQUEST_ID;
import static com.spring_boot.payment_ms.TestData.TOKEN;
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
    void create_validRequest_returns201AndForwardsHeaders() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        MvcResult result = createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isCreated())
                .andExpect(header().string(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID))
                .andExpect(jsonPath("$.accountId").value(ACCOUNT_ID))
                .andExpect(jsonPath("$.status").value(PaymentStatus.COMPLETED.name()))
                .andReturn();

        Long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        assertThat(paymentRepository.findById(id).orElseThrow().getStatus()).isEqualTo(PaymentStatus.COMPLETED);

        ACCOUNT_MS.verify(getRequestedFor(urlPathEqualTo(ACCOUNT_URL))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(TOKEN))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(REQUEST_ID))
                .withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo(LANGUAGE))
                .withHeader(TRACEPARENT, matching(TRACEPARENT_FORMAT)));
        ACCOUNT_MS.verify(postRequestedFor(urlPathEqualTo(DEBIT_URL))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(TOKEN))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(REQUEST_ID))
                .withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo(LANGUAGE))
                .withHeader(TRACEPARENT, matching(TRACEPARENT_FORMAT))
                .withRequestBody(equalToJson("{\"amount\":" + AMOUNT + "}")));

        String getTraceparent = ACCOUNT_MS.findAll(getRequestedFor(urlPathEqualTo(ACCOUNT_URL))).get(0).getHeader(TRACEPARENT);
        String debitTraceparent = ACCOUNT_MS.findAll(postRequestedFor(urlPathEqualTo(DEBIT_URL))).get(0).getHeader(TRACEPARENT);
        assertThat(debitTraceparent.split("-")[1]).isEqualTo(getTraceparent.split("-")[1]);
    }

    @Test
    void create_noRequestIdHeader_forwardsGeneratedId() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        MvcResult result = mockMvc.perform(post(PAYMENTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(Currency.AZN)))
                .andExpect(status().isCreated())
                .andReturn();

        String generatedId = result.getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        ACCOUNT_MS.verify(getRequestedFor(urlPathEqualTo(ACCOUNT_URL))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(generatedId)));
        ACCOUNT_MS.verify(postRequestedFor(urlPathEqualTo(DEBIT_URL))
                .withHeader(RequestIdFilter.REQUEST_ID_HEADER, equalTo(generatedId)));
    }

    @Test
    void create_accountBlocked_returns400() throws Exception {
        stubAccount(AccountStatus.BLOCKED, Currency.AZN);

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_ACTIVE.getCode()));

        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_currencyMismatch_returns400() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);

        createPayment(Currency.USD, TOKEN)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.CURRENCY_MISMATCH.getCode()));

        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_accountNotFound_returns404WithRemoteMessage() throws Exception {
        stubAccountError(HttpStatus.NOT_FOUND, REMOTE_MESSAGE);

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));
    }

    @Test
    void create_noToken_returns401WithRemoteMessage() throws Exception {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL))
                .withHeader(HttpHeaders.AUTHORIZATION, absent())
                .willReturn(errorResponse(HttpStatus.UNAUTHORIZED, REMOTE_MESSAGE)));

        createPayment(Currency.AZN, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_UNAUTHORIZED.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));

        ACCOUNT_MS.verify(getRequestedFor(urlPathEqualTo(ACCOUNT_URL)).withoutHeader(HttpHeaders.AUTHORIZATION));
    }

    @Test
    void create_otherUsersAccount_returns403WithRemoteMessage() throws Exception {
        stubAccountError(HttpStatus.FORBIDDEN, REMOTE_MESSAGE);

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_FORBIDDEN.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));
    }

    @Test
    void create_accountMsServerError_returns503() throws Exception {
        stubAccountError(HttpStatus.INTERNAL_SERVER_ERROR, REMOTE_MESSAGE);

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_ERROR.getCode()));
    }

    @Test
    void create_connectionFails_returns503() throws Exception {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE.getCode()));
    }

    @Test
    void create_accountMsSlowerThanReadTimeout_returns503() throws Exception {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL))
                .willReturn(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE)).withFixedDelay(readTimeout * 2)));

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE.getCode()));
    }

    @Test
    void create_accountMsSlowButUnderReadTimeout_returns201() throws Exception {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL))
                .willReturn(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE)).withFixedDelay(readTimeout / 2)));
        stubDebitOk();

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isCreated());
    }

    @Test
    void create_debitRejected_returns400AndSavesFailed() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(DEBIT_URL))
                .willReturn(errorResponse(HttpStatus.BAD_REQUEST, REMOTE_MESSAGE)));

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_REQUEST_REJECTED.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));

        assertThat(latestPayment().getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    void create_debitServerError_returns503OutcomeUnknownAndLeavesPending() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(DEBIT_URL))
                .willReturn(errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, REMOTE_MESSAGE)));

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.PAYMENT_OUTCOME_UNKNOWN.getCode()));

        assertThat(latestPayment().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void create_debitSlowerThanReadTimeout_returns503OutcomeUnknownAndLeavesPending() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(DEBIT_URL))
                .willReturn(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE)).withFixedDelay(readTimeout * 2)));

        MvcResult result = createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.PAYMENT_OUTCOME_UNKNOWN.getCode()))
                .andReturn();

        Payment latest = latestPayment();
        assertThat(latest.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.message")).contains(String.valueOf(latest.getId()));
    }

    @Test
    void create_debitConflict_returns409AndSavesFailed() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(DEBIT_URL))
                .willReturn(errorResponse(HttpStatus.CONFLICT, REMOTE_MESSAGE)));

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_CONFLICT.getCode()))
                .andExpect(jsonPath("$.message").value(REMOTE_MESSAGE));

        assertThat(latestPayment().getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    void create_langParamWithoutHeader_sendsLanguageToAccountMs() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        mockMvc.perform(post(PAYMENTS_URL).param("lang", "ru").header(HttpHeaders.AUTHORIZATION, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(paymentJson(Currency.AZN)))
                .andExpect(status().isCreated());

        ACCOUNT_MS.verify(getRequestedFor(urlPathEqualTo(ACCOUNT_URL)).withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo("ru")));
        ACCOUNT_MS.verify(postRequestedFor(urlPathEqualTo(DEBIT_URL)).withHeader(HttpHeaders.ACCEPT_LANGUAGE, equalTo("ru")));
    }

    @Test
    void create_manyServerErrors_opensCircuit() throws Exception {
        stubAccountError(HttpStatus.INTERNAL_SERVER_ERROR, REMOTE_MESSAGE);

        for (int i = 0; i < callsToOpenCircuit; i++) {
            createPayment(Currency.AZN, TOKEN)
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_SERVICE_ERROR.getCode()));
        }

        createPayment(Currency.AZN, TOKEN)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_CIRCUIT_OPEN.getCode()));

        ACCOUNT_MS.verify(callsToOpenCircuit, getRequestedFor(urlPathEqualTo(ACCOUNT_URL)));
        assertThat(circuitBreakerRegistry.find("AccountClientgetByAccountNumberString")).isPresent();
    }

    @Test
    void create_manyNotFoundErrors_keepsCircuitClosed() throws Exception {
        stubAccountError(HttpStatus.NOT_FOUND, REMOTE_MESSAGE);

        for (int i = 0; i <= callsToOpenCircuit; i++) {
            createPayment(Currency.AZN, TOKEN)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_FOUND.getCode()));
        }

        ACCOUNT_MS.verify(callsToOpenCircuit + 1, getRequestedFor(urlPathEqualTo(ACCOUNT_URL)));
    }

    @Test
    void create_manyDebitRejections_keepsDebitCircuitClosed() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(DEBIT_URL))
                .willReturn(errorResponse(HttpStatus.BAD_REQUEST, REMOTE_MESSAGE)));

        for (int i = 0; i <= callsToOpenCircuit; i++) {
            createPayment(Currency.AZN, TOKEN)
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_REQUEST_REJECTED.getCode()));
        }

        ACCOUNT_MS.verify(callsToOpenCircuit + 1, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
        assertThat(circuitBreakerRegistry.find("AccountClientdebitStringDebitRequest")).isPresent();
    }

    private ResultActions createPayment(Currency currency, String token) throws Exception {
        MockHttpServletRequestBuilder request = post(PAYMENTS_URL)
                .header(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID)
                .header(HttpHeaders.ACCEPT_LANGUAGE, LANGUAGE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(paymentJson(currency));

        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, token);
        }

        return mockMvc.perform(request);
    }

    private Payment latestPayment() {
        return paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(1)).get(0);
    }
}
