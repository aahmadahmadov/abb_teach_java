package com.spring_boot.payment_ms.client.account;

import com.spring_boot.payment_ms.client.account.dto.AccountResponse;
import com.spring_boot.payment_ms.client.account.dto.DebitRequest;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.AccountServiceUnavailableException;
import com.spring_boot.payment_ms.exception.BaseException;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class AccountClientFallbackFactory implements FallbackFactory<AccountClient> {

    @Override
    public AccountClient create(Throwable cause) {
        RuntimeException exception = toException(cause);

        return new AccountClient() {

            @Override
            public AccountResponse getByAccountNumber(String accountNumber) {
                throw exception;
            }

            @Override
            public AccountResponse debit(String authorization, String accountNumber, DebitRequest request) {
                throw exception;
            }

            @Override
            public AccountResponse reverse(String authorization, String accountNumber, DebitRequest request) {
                throw exception;
            }
        };
    }

    private RuntimeException toException(Throwable cause) {
        if (cause instanceof BaseException baseException) {
            return baseException;
        }

        log.warn("account-ms call failed: {}", cause.getClass().getSimpleName());

        if (cause instanceof CallNotPermittedException) {
            return new AccountServiceUnavailableException(ErrorCode.ACCOUNT_CIRCUIT_OPEN);
        }

        if (cause instanceof RetryableException) {
            return new AccountServiceUnavailableException(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE);
        }

        return new AccountServiceUnavailableException(ErrorCode.ACCOUNT_SERVICE_ERROR);
    }
}
