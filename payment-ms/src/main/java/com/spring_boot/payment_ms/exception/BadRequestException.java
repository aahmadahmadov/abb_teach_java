package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class BadRequestException extends BaseException {

    public BadRequestException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public BadRequestException(String remoteMessage) {
        super(ErrorCode.ACCOUNT_REQUEST_REJECTED, remoteMessage);
    }
}
