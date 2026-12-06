package com.spring_boot.payment_ms.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.LocaleResolver;

import java.util.Locale;

public class LanguageLocaleResolver implements LocaleResolver {

    private static final Locale AZ = Locale.of("az");

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        String lang = request.getParameter("lang");

        if (lang == null || lang.isBlank()) {
            lang = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
        }

        if (lang == null || lang.isBlank()) {
            return AZ;
        }

        String code = lang.split("[,;-]")[0].trim().toLowerCase();

        return switch (code) {
            case "en", "eng" -> Locale.of("en");
            case "ru", "rus" -> Locale.of("ru");
            default -> AZ;
        };
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
    }
}
