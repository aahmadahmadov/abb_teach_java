package com.spring_boot.payment_ms.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static org.assertj.core.api.Assertions.assertThat;

class AzAccountNumberValidatorTest {

    private final AzAccountNumberValidator validator = new AzAccountNumberValidator();

    @Test
    void isValid_azAnd16Digits_returnsTrue() {
        boolean result = validator.isValid(ACCOUNT_NUMBER, null);

        assertThat(result).isTrue();
    }

    @Test
    void isValid_null_returnsTrue() {
        boolean result = validator.isValid(null, null);

        assertThat(result).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "AZ123", "AZ00000000000000012", "az0000000000000001", "TR0000000000000001", "AZ000000000000000A", " AZ0000000000000001"})
    void isValid_wrongFormat_returnsFalse(String value) {
        boolean result = validator.isValid(value, null);

        assertThat(result).isFalse();
    }
}
