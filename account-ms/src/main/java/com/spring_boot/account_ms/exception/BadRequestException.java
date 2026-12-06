package com.spring_boot.account_ms.exception;

import com.spring_boot.account_ms.enums.ErrorCode;

public class BadRequestException extends BaseException {

    public BadRequestException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }
}
