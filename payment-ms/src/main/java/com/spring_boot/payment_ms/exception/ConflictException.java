package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class ConflictException extends BaseException {

    public ConflictException(String remoteMessage) {
        super(ErrorCode.ACCOUNT_CONFLICT, remoteMessage);
    }
}
