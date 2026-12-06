package com.spring_boot.account_ms.exception;

import com.spring_boot.account_ms.enums.ErrorCode;

public class ConflictException extends BaseException {

    public ConflictException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }
}
