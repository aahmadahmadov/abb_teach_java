package com.spring_boot.payment_ms.integration;

import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.idempotency.IdempotencyAspect;
import com.spring_boot.payment_ms.idempotency.IdempotencyCleanupJob;
import com.spring_boot.payment_ms.idempotency.IdempotencyKey;
import com.spring_boot.payment_ms.idempotency.IdempotencyKeyRepository;
import com.spring_boot.payment_ms.idempotency.IdempotencyStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.LOCALES;
import static com.spring_boot.payment_ms.TestData.OTHER_USER_ID;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IdempotencyFeatureTest extends IntegrationTestBase {

    private static final String INVALID_KEY = "short";
    private static final String REPLAYED = Boolean.TRUE.toString();

    @Autowired
    private MessageSource messageSource;

    @Autowired
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Autowired
    private IdempotencyCleanupJob idempotencyCleanupJob;

    @ParameterizedTest
    @MethodSource(LOCALES)
    void create_noKey_returnsBadRequestKeyMissingInChosenLanguage(Locale locale) throws Exception {
        mockMvc.perform(post(PAYMENTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, userToken(USER_ID))
                        .header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(Currency.AZN)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.IDEMPOTENCY_KEY_MISSING.getCode()))
                .andExpect(jsonPath("$.message").value(messageSource.getMessage(ErrorCode.IDEMPOTENCY_KEY_MISSING.getMessageKey(), null, locale)));

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void create_invalidKey_returnsBadRequestKeyInvalid() throws Exception {
        postPayment(userToken(USER_ID), INVALID_KEY, paymentJson(Currency.AZN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.IDEMPOTENCY_KEY_INVALID.getCode()));

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void create_sameKeyAndBodyTwice_replaysCreatedWithoutSecondDebit() throws Exception {
        String token = userToken(USER_ID);
        String key = newKey();
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        MvcResult first = postPayment(token, key, paymentJson(Currency.AZN))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyAspect.REPLAYED_HEADER))
                .andReturn();
        MvcResult second = postPayment(token, key, paymentJson(Currency.AZN))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyAspect.REPLAYED_HEADER, REPLAYED))
                .andExpect(jsonPath("$.status").value(PaymentStatus.COMPLETED.name()))
                .andReturn();

        assertThat(readId(second)).isEqualTo(readId(first));
        ACCOUNT_MS.verify(1, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
        IdempotencyKey saved = idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, key).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(IdempotencyStatus.COMPLETED);
        assertThat(saved.getResponseStatus()).isEqualTo(HttpStatus.CREATED.value());
    }

    @Test
    void create_sameKeyAfterPending_replaysAcceptedWithoutSecondDebit() throws Exception {
        String token = userToken(USER_ID);
        String key = newKey();
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebit(errorResponse(HttpStatus.SERVICE_UNAVAILABLE, REMOTE_MESSAGE));

        MvcResult first = postPayment(token, key, paymentJson(Currency.AZN))
                .andExpect(status().isAccepted())
                .andReturn();
        MvcResult second = postPayment(token, key, paymentJson(Currency.AZN))
                .andExpect(status().isAccepted())
                .andExpect(header().string(IdempotencyAspect.REPLAYED_HEADER, REPLAYED))
                .andExpect(jsonPath("$.status").value(PaymentStatus.PENDING.name()))
                .andReturn();

        assertThat(readId(second)).isEqualTo(readId(first));
        ACCOUNT_MS.verify(1, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_sameKeyOtherBody_returnsUnprocessableKeyReused() throws Exception {
        String token = userToken(USER_ID);
        String key = newKey();
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();
        postPayment(token, key, paymentJson(Currency.AZN)).andExpect(status().isCreated());

        postPayment(token, key, paymentJson(Currency.AZN, AMOUNT.add(BigDecimal.ONE)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCode.IDEMPOTENCY_KEY_REUSED.getCode()));

        ACCOUNT_MS.verify(1, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_sameKeyOtherUser_isIndependent() throws Exception {
        String key = newKey();
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        MvcResult first = postPayment(userToken(USER_ID), key, paymentJson(Currency.AZN))
                .andExpect(status().isCreated())
                .andReturn();
        MvcResult second = postPayment(userToken(OTHER_USER_ID), key, paymentJson(Currency.AZN))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyAspect.REPLAYED_HEADER))
                .andReturn();

        assertThat(readId(second)).isNotEqualTo(readId(first));
        ACCOUNT_MS.verify(2, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_sameKeyStillInProgress_returnsConflict() throws Exception {
        String token = userToken(USER_ID);
        String key = newKey();
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();
        postPayment(token, key, paymentJson(Currency.AZN)).andExpect(status().isCreated());
        IdempotencyKey saved = idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, key).orElseThrow();
        saved.setStatus(IdempotencyStatus.IN_PROGRESS);
        idempotencyKeyRepository.save(saved);

        postPayment(token, key, paymentJson(Currency.AZN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS.getCode()));

        ACCOUNT_MS.verify(1, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void create_failedRequest_freesKeyForRetry() throws Exception {
        String token = userToken(USER_ID);
        String key = newKey();
        stubAccount(AccountStatus.BLOCKED, Currency.AZN);

        postPayment(token, key, paymentJson(Currency.AZN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_ACTIVE.getCode()));
        assertThat(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, key)).isEmpty();

        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();
        postPayment(token, key, paymentJson(Currency.AZN))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyAspect.REPLAYED_HEADER));
    }

    @Test
    void create_serviceToken_returnsForbiddenAccessDenied() throws Exception {
        postPayment(serviceToken(), newKey(), paymentJson(Currency.AZN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void deleteExpired_oneExpiredOneActive_deletesOnlyExpired() {
        IdempotencyKey expired = idempotencyKeyRepository.save(key(newKey(), LocalDateTime.now().minusMinutes(1)));
        IdempotencyKey active = idempotencyKeyRepository.save(key(newKey(), LocalDateTime.now().plusHours(1)));

        idempotencyCleanupJob.deleteExpired();

        assertThat(idempotencyKeyRepository.findById(expired.getId())).isEmpty();
        assertThat(idempotencyKeyRepository.findById(active.getId())).isPresent();
    }

    private IdempotencyKey key(String idempotencyKey, LocalDateTime expiresAt) {
        IdempotencyKey key = new IdempotencyKey();
        key.setUserId(USER_ID);
        key.setIdempotencyKey(idempotencyKey);
        key.setRequestPath("POST " + PAYMENTS_URL);
        key.setRequestHash("a".repeat(64));
        key.setStatus(IdempotencyStatus.COMPLETED);
        key.setExpiresAt(expiresAt);
        return key;
    }
}
