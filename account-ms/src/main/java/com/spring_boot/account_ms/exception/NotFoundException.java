package com.spring_boot.account_ms.exception;

import com.spring_boot.account_ms.enums.ErrorCode;

public class NotFoundException extends BaseException {

    public NotFoundException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }
}
