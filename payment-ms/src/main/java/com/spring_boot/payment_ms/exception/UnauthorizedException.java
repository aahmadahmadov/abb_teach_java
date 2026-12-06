package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class UnauthorizedException extends BaseException {

    public UnauthorizedException(String remoteMessage) {
        super(ErrorCode.ACCOUNT_UNAUTHORIZED, remoteMessage);
    }
}
