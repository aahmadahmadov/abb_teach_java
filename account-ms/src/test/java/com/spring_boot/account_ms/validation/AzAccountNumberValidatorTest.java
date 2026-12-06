package com.spring_boot.account_ms.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AzAccountNumberValidatorTest {

    private final AzAccountNumberValidator validator = new AzAccountNumberValidator();

    @Test
    void isValid_null_returnsTrue() {
        assertThat(validator.isValid(null, null)).isTrue();
    }

    @Test
    void isValid_azAnd16Digits_returnsTrue() {
        assertThat(validator.isValid("AZ0000000000000001", null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "AZ000000000000001", "AZ00000000000000011", "az0000000000000001", "TR0000000000000001", "AZ000000000000000A"})
    void isValid_wrongFormat_returnsFalse(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }
}
