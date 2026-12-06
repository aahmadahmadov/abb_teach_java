package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class AccountServiceUnavailableException extends BaseException {

    public AccountServiceUnavailableException(String remoteMessage) {
        super(ErrorCode.ACCOUNT_SERVICE_ERROR, remoteMessage);
    }

    public AccountServiceUnavailableException(ErrorCode errorCode) {
        super(errorCode);
    }
}
