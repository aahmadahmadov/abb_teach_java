package com.spring_boot.payment_ms.config;

import com.spring_boot.payment_ms.TestData;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.ValidationMessage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class MessageBundlesTest {

    private static final String MESSAGES = "i18n/messages";
    private static final String OPENAPI = "i18n/openapi";
    private static final String PROPERTIES = ".properties";

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void messages_everyErrorCode_hasTextInEveryLanguage(Locale locale) throws IOException {
        Properties messages = load(MESSAGES, locale);

        for (ErrorCode errorCode : ErrorCode.values()) {
            assertThat(messages).containsKey(errorCode.getMessageKey());
        }
    }

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void messages_everyValidationMessage_hasTextInEveryLanguage(Locale locale) throws IOException {
        Properties messages = load(MESSAGES, locale);

        for (ValidationMessage validationMessage : ValidationMessage.values()) {
            assertThat(messages).containsKey(validationMessage.getKey().replaceAll("[{}]", ""));
        }
    }

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void messages_everyLanguage_hasSameKeysAsAzerbaijani(Locale locale) throws IOException {
        assertThat(load(MESSAGES, locale).keySet()).isEqualTo(load(MESSAGES, LanguageLocaleResolver.AZ).keySet());
    }

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void openapi_everyLanguage_hasSameKeysAsAzerbaijani(Locale locale) throws IOException {
        assertThat(load(OPENAPI, locale).keySet()).isEqualTo(load(OPENAPI, LanguageLocaleResolver.AZ).keySet());
    }

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void openapi_errorMessageExample_equalsRealPaymentNotFoundText(Locale locale) throws IOException {
        String text = load(MESSAGES, locale).getProperty(ErrorCode.PAYMENT_NOT_FOUND.getMessageKey());

        assertThat(load(OPENAPI, locale).getProperty("api.schema.errorResponse.message.example"))
                .isEqualTo(text.replace("{0}", String.valueOf(TestData.UNKNOWN_PAYMENT_ID)));
    }

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void openapi_errorsExample_equalsRealRequiredText(Locale locale) throws IOException {
        String required = load(MESSAGES, locale).getProperty(ValidationMessage.REQUIRED.getKey().replaceAll("[{}]", ""));

        assertThat(load(OPENAPI, locale).getProperty("api.schema.errorResponse.errors.example"))
                .isEqualTo("{\"amount\": \"" + required + "\"}");
    }

    private Properties load(String baseName, Locale locale) throws IOException {
        String path = baseName + PROPERTIES;
        if (!locale.equals(LanguageLocaleResolver.AZ)) {
            path = baseName + "_" + locale.getLanguage() + PROPERTIES;
        }

        Properties properties = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
