package com.spring_boot.payment_ms.integration;

import com.spring_boot.payment_ms.client.account.AccountClient;
import com.spring_boot.payment_ms.client.account.dto.DebitRequest;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.AccountServiceUnavailableException;
import com.spring_boot.payment_ms.exception.BaseException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.SERVICE_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountCircuitBreakerIntegrationTest extends IntegrationTestBase {

    private static final String ACCOUNT_MS_CONFIG = "account-ms";
    private static final String LOOKUP_CIRCUIT = "AccountClientgetByAccountNumberString";
    private static final String DEBIT_CIRCUIT = "AccountClientdebitStringStringDebitRequest";
    private static final String REVERSE_CIRCUIT = "AccountClientreverseStringStringDebitRequest";

    private final DebitRequest debitRequest = new DebitRequest(AMOUNT, UUID.randomUUID().toString());

    @Autowired
    private AccountClient accountClient;

    @Test
    void accountClient_everyMethod_usesAccountMsConfigNotDefault() {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();
        stubReverseOk();

        accountClient.getByAccountNumber(ACCOUNT_NUMBER);
        accountClient.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest);
        accountClient.reverse(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest);

        CircuitBreakerConfig expected = accountMsConfig();
        assertThat(expected.getSlidingWindowSize()).isNotEqualTo(circuitBreakerRegistry.getDefaultConfig().getSlidingWindowSize());

        for (String name : List.of(LOOKUP_CIRCUIT, DEBIT_CIRCUIT, REVERSE_CIRCUIT)) {
            CircuitBreakerConfig config = circuit(name).getCircuitBreakerConfig();
            assertThat(config.getSlidingWindowSize()).as(name).isEqualTo(expected.getSlidingWindowSize());
            assertThat(config.getMinimumNumberOfCalls()).as(name).isEqualTo(expected.getMinimumNumberOfCalls());
            assertThat(config.getFailureRateThreshold()).as(name).isEqualTo(expected.getFailureRateThreshold());
            assertThat(config.getWaitIntervalFunctionInOpenState().apply(1)).as(name).isEqualTo(expected.getWaitIntervalFunctionInOpenState().apply(1));
        }
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "CONFLICT"})
    void getByAccountNumber_clientErrorsBeyondWindow_keepCircuitClosed(HttpStatus status) {
        stubAccountError(status, REMOTE_MESSAGE);
        int calls = accountMsConfig().getSlidingWindowSize() + 1;

        for (int i = 0; i < calls; i++) {
            assertThatThrownBy(() -> accountClient.getByAccountNumber(ACCOUNT_NUMBER)).isInstanceOf(BaseException.class);
        }

        assertThat(circuit(LOOKUP_CIRCUIT).getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(circuit(LOOKUP_CIRCUIT).getMetrics().getNumberOfFailedCalls()).isZero();
        ACCOUNT_MS.verify(calls, getRequestedFor(urlPathEqualTo(ACCOUNT_URL)));
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "CONFLICT"})
    void debit_clientErrorsBeyondWindow_keepCircuitClosed(HttpStatus status) {
        stubDebit(errorResponse(status, REMOTE_MESSAGE));
        int calls = accountMsConfig().getSlidingWindowSize() + 1;

        for (int i = 0; i < calls; i++) {
            assertThatThrownBy(() -> accountClient.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest)).isInstanceOf(BaseException.class);
        }

        assertThat(circuit(DEBIT_CIRCUIT).getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(circuit(DEBIT_CIRCUIT).getMetrics().getNumberOfFailedCalls()).isZero();
        ACCOUNT_MS.verify(calls, postRequestedFor(urlPathEqualTo(DEBIT_URL)));
    }

    @Test
    void getByAccountNumber_serverErrorsReachMinimumCalls_opensCircuitAndNextCallFailsFast() {
        stubAccountError(HttpStatus.INTERNAL_SERVER_ERROR, REMOTE_MESSAGE);
        int calls = accountMsConfig().getMinimumNumberOfCalls();

        for (int i = 0; i < calls; i++) {
            assertThatThrownBy(() -> accountClient.getByAccountNumber(ACCOUNT_NUMBER))
                    .isInstanceOf(AccountServiceUnavailableException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.ACCOUNT_SERVICE_ERROR);
        }

        assertThat(circuit(LOOKUP_CIRCUIT).getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThatThrownBy(() -> accountClient.getByAccountNumber(ACCOUNT_NUMBER))
                .isInstanceOf(AccountServiceUnavailableException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_CIRCUIT_OPEN);
        ACCOUNT_MS.verify(calls, getRequestedFor(urlPathEqualTo(ACCOUNT_URL)));
    }

    @Test
    void debit_serverErrorsReachMinimumCalls_opensOnlyDebitCircuit() {
        stubDebit(errorResponse(HttpStatus.SERVICE_UNAVAILABLE, REMOTE_MESSAGE));
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        int calls = accountMsConfig().getMinimumNumberOfCalls();

        for (int i = 0; i < calls; i++) {
            assertThatThrownBy(() -> accountClient.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest)).isInstanceOf(AccountServiceUnavailableException.class);
        }

        assertThat(circuit(DEBIT_CIRCUIT).getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(accountClient.getByAccountNumber(ACCOUNT_NUMBER).accountNumber()).isEqualTo(ACCOUNT_NUMBER);
        assertThat(circuit(LOOKUP_CIRCUIT).getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    private CircuitBreakerConfig accountMsConfig() {
        return circuitBreakerRegistry.getConfiguration(ACCOUNT_MS_CONFIG).orElseThrow();
    }

    private CircuitBreaker circuit(String name) {
        return circuitBreakerRegistry.find(name).orElseThrow();
    }
}
