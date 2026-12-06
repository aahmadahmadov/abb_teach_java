package com.spring_boot.account_ms.exception;

import com.spring_boot.account_ms.enums.ErrorCode;

public class ForbiddenException extends BaseException {

    public ForbiddenException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }
}
