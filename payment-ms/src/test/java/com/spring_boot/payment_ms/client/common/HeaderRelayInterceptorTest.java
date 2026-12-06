package com.spring_boot.payment_ms.client.common;

import com.spring_boot.payment_ms.config.LanguageLocaleResolver;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

import static com.spring_boot.payment_ms.TestData.REQUEST_ID;
import static com.spring_boot.payment_ms.TestData.SERVICE_TOKEN;
import static com.spring_boot.payment_ms.TestData.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;

class HeaderRelayInterceptorTest {

    private static final String MDC_REQUEST_ID = "mdc-req-0001";

    private final HeaderRelayInterceptor interceptor = new HeaderRelayInterceptor();

    @AfterEach
    void cleanUp() {
        RequestContextHolder.resetRequestAttributes();
        LocaleContextHolder.resetLocaleContext();
        MDC.clear();
    }

    @Test
    void apply_tokenPresent_relaysAuthorization() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, TOKEN);
        setCurrentRequest(request);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(HttpHeaders.AUTHORIZATION)).containsExactly(TOKEN);
    }

    @Test
    void apply_authorizationAlreadySet_keepsIt() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, TOKEN);
        setCurrentRequest(request);
        RequestTemplate template = new RequestTemplate();
        template.header(HttpHeaders.AUTHORIZATION, SERVICE_TOKEN);

        interceptor.apply(template);

        assertThat(template.headers().get(HttpHeaders.AUTHORIZATION)).containsExactly(SERVICE_TOKEN);
    }

    @Test
    void apply_tokenMissing_addsNoAuthorization() {
        setCurrentRequest(new MockHttpServletRequest());
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);
    }

    @Test
    void apply_localeFromRequest_sendsItsLanguage() {
        LocaleContextHolder.setLocale(LanguageLocaleResolver.EN);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(HttpHeaders.ACCEPT_LANGUAGE)).containsExactly(LanguageLocaleResolver.EN.getLanguage());
    }

    @Test
    void apply_requestIdInMdc_usesMdcValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID);
        setCurrentRequest(request);
        MDC.put(RequestIdFilter.REQUEST_ID, MDC_REQUEST_ID);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(RequestIdFilter.REQUEST_ID_HEADER)).containsExactly(MDC_REQUEST_ID);
    }

    @Test
    void apply_requestIdOnlyInHeader_usesHeaderValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID);
        setCurrentRequest(request);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(RequestIdFilter.REQUEST_ID_HEADER)).containsExactly(REQUEST_ID);
    }

    @Test
    void apply_noRequestContext_createsNewRequestId() {
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        String requestId = template.headers().get(RequestIdFilter.REQUEST_ID_HEADER).iterator().next();
        assertThat(UUID.fromString(requestId)).isNotNull();
        assertThat(template.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);
    }

    private void setCurrentRequest(MockHttpServletRequest request) {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
