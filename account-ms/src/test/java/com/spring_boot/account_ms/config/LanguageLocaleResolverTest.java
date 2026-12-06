package com.spring_boot.account_ms.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class LanguageLocaleResolverTest {

    private static final String LANG_PARAM = "lang";

    private final LanguageLocaleResolver resolver = new LanguageLocaleResolver();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @Test
    void resolveLocale_nothingSent_returnsAz() {
        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.AZ);
    }

    @Test
    void resolveLocale_langParam_returnsThatLanguage() {
        request.setParameter(LANG_PARAM, LanguageLocaleResolver.EN.getLanguage());

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.EN);
    }

    @Test
    void resolveLocale_browserHeader_returnsFirstLanguage() {
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, "ru-RU,ru;q=0.9,en;q=0.8");

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.RU);
    }

    @Test
    void resolveLocale_paramAndHeader_paramWins() {
        request.setParameter(LANG_PARAM, LanguageLocaleResolver.RU.getLanguage());
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, LanguageLocaleResolver.EN.getLanguage());

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.RU);
    }

    @Test
    void resolveLocale_blankParam_usesHeader() {
        request.setParameter(LANG_PARAM, " ");
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, LanguageLocaleResolver.EN.getLanguage());

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.EN);
    }

    @Test
    void resolveLocale_threeLetterCodes_areAccepted() {
        MockHttpServletRequest ruRequest = new MockHttpServletRequest();
        request.setParameter(LANG_PARAM, "eng");
        ruRequest.setParameter(LANG_PARAM, "rus");

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.EN);
        assertThat(resolver.resolveLocale(ruRequest)).isEqualTo(LanguageLocaleResolver.RU);
    }

    @Test
    void resolveLocale_unknownLanguage_returnsAz() {
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, "de");

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.AZ);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-", ",", ";", ",en"})
    void resolveLocale_onlySeparators_returnsAz(String lang) {
        request.setParameter(LANG_PARAM, lang);

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.AZ);
    }

    @Test
    void setLocale_anyLocale_doesNotChangeResolution() {
        resolver.setLocale(request, new MockHttpServletResponse(), Locale.GERMAN);

        assertThat(resolver.resolveLocale(request)).isEqualTo(LanguageLocaleResolver.AZ);
    }
}
