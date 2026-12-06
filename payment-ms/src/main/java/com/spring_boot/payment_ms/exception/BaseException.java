package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Arrays;

@Getter
public abstract class BaseException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Object[] args;
    private final String remoteMessage;

    protected BaseException(ErrorCode errorCode, Object... args) {
        super(errorCode.getCode() + " " + errorCode.getMessageKey());
        this.errorCode = errorCode;
        this.args = Arrays.stream(args).map(String::valueOf).toArray();
        this.remoteMessage = null;
    }

    protected BaseException(ErrorCode errorCode, String remoteMessage) {
        super(errorCode.getCode() + " " + errorCode.getMessageKey());
        this.errorCode = errorCode;
        this.args = new Object[0];
        this.remoteMessage = remoteMessage;
    }

    public HttpStatus getStatus() {
        return errorCode.getStatus();
    }
}
