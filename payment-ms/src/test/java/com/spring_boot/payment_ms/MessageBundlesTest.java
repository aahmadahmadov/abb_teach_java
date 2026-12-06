package com.spring_boot.payment_ms;

import com.spring_boot.payment_ms.enums.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class MessageBundlesTest {

    @ParameterizedTest
    @ValueSource(strings = {"i18n/messages", "i18n/openapi"})
    void bundles_allLanguages_haveSameKeys(String basename) throws IOException {
        Properties az = load(basename + ".properties");
        Properties en = load(basename + "_en.properties");
        Properties ru = load(basename + "_ru.properties");

        assertThat(az).isNotEmpty();
        assertThat(en.keySet()).isEqualTo(az.keySet());
        assertThat(ru.keySet()).isEqualTo(az.keySet());
    }

    @Test
    void errorCodes_allHaveMessageInBundle() throws IOException {
        Properties az = load("i18n/messages.properties");

        for (ErrorCode errorCode : ErrorCode.values()) {
            assertThat(az).as(errorCode.getCode()).containsKey(errorCode.getMessageKey());
        }
    }

    private Properties load(String file) throws IOException {
        Properties properties = new Properties();

        try (InputStream input = getClass().getClassLoader().getResourceAsStream(file)) {
            assertThat(input).as(file).isNotNull();
            properties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        }

        return properties;
    }
}
