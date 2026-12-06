package com.spring_boot.payment_ms.integration;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.job.PaymentExpiryJob;
import com.spring_boot.payment_ms.job.PaymentExpiryProperties;
import com.spring_boot.payment_ms.job.PaymentRetryJob;
import com.spring_boot.payment_ms.job.PaymentRetryProperties;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.LocalDateTime;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.spring_boot.payment_ms.TestData.BALANCE;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;

class PaymentJobsIntegrationTest extends IntegrationTestBase {

    @Autowired
    private PaymentRetryJob paymentRetryJob;

    @Autowired
    private PaymentExpiryJob paymentExpiryJob;

    @Autowired
    private PaymentRetryProperties retryProperties;

    @Autowired
    private PaymentExpiryProperties expiryProperties;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void closeOpenPaymentsFromOtherTests() {
        jdbcTemplate.update("UPDATE payments SET status = ? WHERE status IN (?, ?)",
                PaymentStatus.FAILED.name(), PaymentStatus.PENDING.name(), PaymentStatus.EXPIRING.name());
    }

    @Test
    void retryPending_oldPendingAndDebitOk_completesWithSameReferenceAndServiceToken() {
        stubDebitOk();
        Payment payment = pendingCreatedAgo(retryAge());

        paymentRetryJob.retryPending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.COMPLETED);
        ACCOUNT_MS.verify(1, postRequestedFor(urlPathEqualTo(DEBIT_URL)).withRequestBody(equalToJson(debitJson(payment))));
        assertServiceToken(ACCOUNT_MS.findAll(postRequestedFor(urlPathEqualTo(DEBIT_URL))).get(0));
        assertThat(ACCOUNT_MS.findAll(postRequestedFor(urlPathEqualTo(DEBIT_URL))).get(0).getHeader(RequestIdFilter.REQUEST_ID_HEADER)).isNotBlank();
        assertThat(MDC.get(RequestIdFilter.REQUEST_ID)).isNull();
    }

    @Test
    void retryPending_debitRejected_savesFailed() {
        stubDebit(errorResponse(HttpStatus.BAD_REQUEST, REMOTE_MESSAGE));
        Payment payment = pendingCreatedAgo(retryAge());

        paymentRetryJob.retryPending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    void retryPending_debitServerError_staysPending() {
        stubDebit(errorResponse(HttpStatus.SERVICE_UNAVAILABLE, REMOTE_MESSAGE));
        Payment payment = pendingCreatedAgo(retryAge());

        paymentRetryJob.retryPending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.PENDING);
        ACCOUNT_MS.verify(1, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void retryPending_freshPending_isNotTouched() {
        stubDebitOk();
        Payment payment = savePayment(PaymentStatus.PENDING, USER_ID);

        paymentRetryJob.retryPending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.PENDING);
        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void retryPending_pendingOlderThanExpireAfter_isLeftToExpiryJob() {
        stubDebitOk();
        Payment payment = pendingCreatedAgo(expiryAge());

        paymentRetryJob.retryPending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.PENDING);
        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void expirePending_oldPendingAndReverseOk_expiresWithSameReferenceAndServiceToken() {
        stubReverseOk();
        Payment payment = pendingCreatedAgo(expiryAge());

        paymentExpiryJob.expirePending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRED);
        ACCOUNT_MS.verify(1, postRequestedFor(urlPathEqualTo(REVERSE_URL)).withRequestBody(equalToJson(debitJson(payment))));
        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
        assertServiceToken(ACCOUNT_MS.findAll(postRequestedFor(urlPathEqualTo(REVERSE_URL))).get(0));
        assertThat(ACCOUNT_MS.findAll(postRequestedFor(urlPathEqualTo(REVERSE_URL))).get(0).getHeader(RequestIdFilter.REQUEST_ID_HEADER)).isNotBlank();
        assertThat(MDC.get(RequestIdFilter.REQUEST_ID)).isNull();
    }

    @Test
    void expirePending_reverseFailsThenSucceeds_staysExpiringThenExpires() {
        stubReverse(errorResponse(HttpStatus.SERVICE_UNAVAILABLE, REMOTE_MESSAGE));
        Payment payment = pendingCreatedAgo(expiryAge());

        paymentExpiryJob.expirePending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRING);

        stubReverseOk();
        paymentExpiryJob.expirePending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.EXPIRED);
        ACCOUNT_MS.verify(2, postRequestedFor(urlPathEqualTo(REVERSE_URL)).withRequestBody(equalToJson(debitJson(payment))));
    }

    @Test
    void expirePending_moreRejectedExpiringThanBatchSize_laterPaymentExpiresOnNextRun() {
        stubReverse(errorResponse(HttpStatus.BAD_REQUEST, REMOTE_MESSAGE));
        for (int i = 0; i <= expiryProperties.batchSize(); i++) {
            savePayment(PaymentStatus.EXPIRING, USER_ID);
        }
        Payment later = savePayment(PaymentStatus.EXPIRING, USER_ID);
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(REVERSE_URL)).atPriority(1)
                .withRequestBody(matchingJsonPath("$.reference", equalTo(later.getReference().toString())))
                .willReturn(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE))));

        paymentExpiryJob.expirePending();

        assertThat(statusOf(later)).isEqualTo(PaymentStatus.EXPIRING);

        paymentExpiryJob.expirePending();

        assertThat(statusOf(later)).isEqualTo(PaymentStatus.EXPIRED);
    }

    @Test
    void expirePending_pendingYoungerThanExpireAfter_isNotTouched() {
        stubReverseOk();
        Payment payment = pendingCreatedAgo(retryAge());

        paymentExpiryJob.expirePending();

        assertThat(statusOf(payment)).isEqualTo(PaymentStatus.PENDING);
        ACCOUNT_MS.verify(0, postRequestedFor(urlPathEqualTo(REVERSE_URL)));
    }

    private Duration retryAge() {
        return retryProperties.retryAfter().multipliedBy(2);
    }

    private Duration expiryAge() {
        return expiryProperties.expireAfter().multipliedBy(2);
    }

    private Payment pendingCreatedAgo(Duration age) {
        Payment payment = savePayment(PaymentStatus.PENDING, USER_ID);
        jdbcTemplate.update("UPDATE payments SET created_at = ? WHERE id = ?", LocalDateTime.now().minus(age), payment.getId());
        return payment;
    }

    private PaymentStatus statusOf(Payment payment) {
        return paymentRepository.findById(payment.getId()).orElseThrow().getStatus();
    }
}
