package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class ForbiddenException extends BaseException {

    public ForbiddenException(String remoteMessage) {
        super(ErrorCode.ACCOUNT_FORBIDDEN, remoteMessage);
    }
}
