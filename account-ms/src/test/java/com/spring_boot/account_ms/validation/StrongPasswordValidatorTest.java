package com.spring_boot.account_ms.validation;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class StrongPasswordValidatorTest {

    private final StrongPasswordValidator validator = new StrongPasswordValidator();

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void isValid_nullOrBlank_returnsTrue(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Test1234", "aB3", "Şifrə2026"})
    void isValid_upperLowerAndDigit_returnsTrue(String value) {
        assertThat(validator.isValid(value, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdefgh", "ABCDEFGH", "12345678", "abcd1234", "ABCD1234", "Abcdefgh", "!@#$%^&*"})
    void isValid_missingUpperLowerOrDigit_returnsFalse(String value) {
        assertThat(validator.isValid(value, null)).isFalse();
    }
}
