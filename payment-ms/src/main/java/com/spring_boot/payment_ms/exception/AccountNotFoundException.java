package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class AccountNotFoundException extends BaseException {

    public AccountNotFoundException(String remoteMessage) {
        super(ErrorCode.ACCOUNT_NOT_FOUND, remoteMessage);
    }
}
