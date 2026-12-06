package com.spring_boot.payment_ms.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.regex.Pattern;

public class AzAccountNumberValidator implements ConstraintValidator<AzAccountNumber, String> {

    private static final Pattern AZ_ACCOUNT_NUMBER = Pattern.compile("^AZ[0-9]{16}$");

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {

        if (value == null) {
            return true;
        }

        return AZ_ACCOUNT_NUMBER.matcher(value).matches();
    }
}
