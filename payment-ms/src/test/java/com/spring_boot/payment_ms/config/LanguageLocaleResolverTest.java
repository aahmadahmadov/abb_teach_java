package com.spring_boot.payment_ms.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class LanguageLocaleResolverTest {

    private static final Locale AZ = Locale.of("az");
    private static final Locale EN = Locale.of("en");
    private static final Locale RU = Locale.of("ru");

    private final LanguageLocaleResolver resolver = new LanguageLocaleResolver();

    @Test
    void resolveLocale_nothingSent_returnsAz() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(resolver.resolveLocale(request)).isEqualTo(AZ);
    }

    @Test
    void resolveLocale_langParamAndHeader_paramWins() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("lang", EN.getLanguage());
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, RU.getLanguage());

        assertThat(resolver.resolveLocale(request)).isEqualTo(EN);
    }

    @Test
    void resolveLocale_blankParamAndBrowserHeader_usesHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("lang", " ");
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, "ru-RU,ru;q=0.9");

        assertThat(resolver.resolveLocale(request)).isEqualTo(RU);
    }

    @Test
    void resolveLocale_longCodes_areAccepted() {
        MockHttpServletRequest english = new MockHttpServletRequest();
        english.setParameter("lang", "ENG");
        MockHttpServletRequest russian = new MockHttpServletRequest();
        russian.setParameter("lang", "rus");

        assertThat(resolver.resolveLocale(english)).isEqualTo(EN);
        assertThat(resolver.resolveLocale(russian)).isEqualTo(RU);
    }

    @Test
    void resolveLocale_unsupportedLanguage_returnsAz() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, "de-DE");

        assertThat(resolver.resolveLocale(request)).isEqualTo(AZ);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-", ",", ";"})
    void resolveLocale_onlySeparator_returnsAz(String lang) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("lang", lang);

        assertThat(resolver.resolveLocale(request)).isEqualTo(AZ);
    }

    @Test
    void setLocale_anyLocale_doesNothing() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        resolver.setLocale(request, null, EN);

        assertThat(resolver.resolveLocale(request)).isEqualTo(AZ);
    }
}
