package com.spring_boot.payment_ms.idempotency;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.BaseException;

public class IdempotencyException extends BaseException {

    public IdempotencyException(ErrorCode errorCode) {
        super(errorCode);
    }
}
