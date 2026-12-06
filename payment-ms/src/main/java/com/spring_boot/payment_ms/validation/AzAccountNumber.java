package com.spring_boot.payment_ms.validation;

import com.spring_boot.payment_ms.enums.ValidationMessage;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = AzAccountNumberValidator.class)
public @interface AzAccountNumber {

    String message() default ValidationMessage.Keys.ACCOUNT_NUMBER_PATTERN;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
