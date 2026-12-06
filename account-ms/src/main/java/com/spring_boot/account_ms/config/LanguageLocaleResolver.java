package com.spring_boot.account_ms.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.LocaleResolver;

import java.util.Locale;

public class LanguageLocaleResolver implements LocaleResolver {

    public static final Locale AZ = Locale.of("az");
    public static final Locale EN = Locale.of("en");
    public static final Locale RU = Locale.of("ru");

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        String lang = request.getParameter("lang");

        if (lang == null || lang.isBlank()) {
            lang = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
        }

        if (lang == null || lang.isBlank()) {
            return AZ;
        }

        String[] parts = lang.split("[,;-]");

        if (parts.length == 0) {
            return AZ;
        }

        String code = parts[0].trim().toLowerCase();

        return switch (code) {
            case "en", "eng" -> EN;
            case "ru", "rus" -> RU;
            default -> AZ;
        };
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
    }
}
