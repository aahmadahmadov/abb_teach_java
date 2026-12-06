package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class ForbiddenException extends BaseException {

    public ForbiddenException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public ForbiddenException(ErrorCode errorCode, String remoteMessage) {
        super(errorCode, remoteMessage);
    }
}
