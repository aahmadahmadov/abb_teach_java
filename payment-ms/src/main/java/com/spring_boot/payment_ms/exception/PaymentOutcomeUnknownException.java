package com.spring_boot.payment_ms.exception;

import com.spring_boot.payment_ms.enums.ErrorCode;

public class PaymentOutcomeUnknownException extends BaseException {

    public PaymentOutcomeUnknownException(Long paymentId) {
        super(ErrorCode.PAYMENT_OUTCOME_UNKNOWN, paymentId);
    }
}
