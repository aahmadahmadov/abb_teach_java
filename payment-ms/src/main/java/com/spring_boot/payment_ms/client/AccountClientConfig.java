package com.spring_boot.payment_ms.client;

import com.spring_boot.payment_ms.logging.RequestIdFilter;
import feign.Logger;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

public class AccountClientConfig {

    @Bean
    public RequestInterceptor authRelayInterceptor() {
        return template -> {
            String requestId = MDC.get(RequestIdFilter.REQUEST_ID);

            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();

                String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
                if (authorization != null) {
                    template.header(HttpHeaders.AUTHORIZATION, authorization);
                }

                String language = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
                if (language != null) {
                    template.header(HttpHeaders.ACCEPT_LANGUAGE, language);
                }

                if (requestId == null) {
                    requestId = request.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
                }
            }

            if (requestId == null) {
                requestId = UUID.randomUUID().toString();
            }

            template.header(RequestIdFilter.REQUEST_ID_HEADER, requestId);
        };
    }

    @Bean
    public ErrorDecoder accountErrorDecoder() {
        return new AccountErrorDecoder();
    }

    @Bean
    public Logger.Level feignLoggerLevel() {
        return Logger.Level.BASIC;
    }
}
