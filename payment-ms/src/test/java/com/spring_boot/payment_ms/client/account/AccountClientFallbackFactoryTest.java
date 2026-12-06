package com.spring_boot.payment_ms.client.account;

import com.spring_boot.payment_ms.client.account.dto.DebitRequest;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.AccountNotFoundException;
import com.spring_boot.payment_ms.exception.AccountServiceUnavailableException;
import com.spring_boot.payment_ms.exception.BadRequestException;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.SERVICE_TOKEN;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountClientFallbackFactoryTest {

    private static final DebitRequest DEBIT_REQUEST = new DebitRequest(AMOUNT, UUID.randomUUID().toString());

    private final AccountClientFallbackFactory factory = new AccountClientFallbackFactory();

    @Test
    void create_businessError_rethrowsSameException() {
        AccountNotFoundException cause = new AccountNotFoundException(REMOTE_MESSAGE);

        AccountClient fallback = factory.create(cause);

        assertThatThrownBy(() -> fallback.getByAccountNumber(ACCOUNT_NUMBER)).isSameAs(cause);
    }

    @Test
    void create_debitRejected_rethrowsSameException() {
        BadRequestException cause = new BadRequestException(ErrorCode.ACCOUNT_REQUEST_REJECTED, REMOTE_MESSAGE);

        AccountClient fallback = factory.create(cause);

        assertThatThrownBy(() -> fallback.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, DEBIT_REQUEST)).isSameAs(cause);
    }

    @Test
    void create_reverseFailed_rethrowsSameException() {
        AccountServiceUnavailableException cause = new AccountServiceUnavailableException(REMOTE_MESSAGE);

        AccountClient fallback = factory.create(cause);

        assertThatThrownBy(() -> fallback.reverse(SERVICE_TOKEN, ACCOUNT_NUMBER, DEBIT_REQUEST)).isSameAs(cause);
    }

    @Test
    void create_circuitOpen_throwsCircuitOpen() {
        CallNotPermittedException cause = CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("test-circuit"));

        AccountClient fallback = factory.create(cause);

        assertThatThrownBy(() -> fallback.getByAccountNumber(ACCOUNT_NUMBER))
                .isInstanceOf(AccountServiceUnavailableException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_CIRCUIT_OPEN);
    }

    @Test
    void create_connectionError_throwsUnreachable() {
        Request request = Request.create(Request.HttpMethod.GET, "http://account-ms", Map.of(), null, StandardCharsets.UTF_8, null);
        RetryableException cause = new RetryableException(HttpStatus.SERVICE_UNAVAILABLE.value(), "connection-error", Request.HttpMethod.GET, (Long) null, request);

        AccountClient fallback = factory.create(cause);

        assertThatThrownBy(() -> fallback.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, DEBIT_REQUEST))
                .isInstanceOf(AccountServiceUnavailableException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE);
    }

    @Test
    void create_otherError_throwsServiceError() {
        AccountClient fallback = factory.create(new IllegalStateException("connection-error"));

        assertThatThrownBy(() -> fallback.reverse(SERVICE_TOKEN, ACCOUNT_NUMBER, DEBIT_REQUEST))
                .isInstanceOf(AccountServiceUnavailableException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_SERVICE_ERROR);
    }
}
