package com.spring_boot.payment_ms.client;

import com.spring_boot.payment_ms.logging.RequestIdFilter;
import feign.Logger;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

import static com.spring_boot.payment_ms.TestData.REQUEST_ID;
import static com.spring_boot.payment_ms.TestData.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;

class AccountClientConfigTest {

    private static final String LANGUAGE = "en";
    private static final String MDC_REQUEST_ID = "mdc-req-0001";

    private final AccountClientConfig config = new AccountClientConfig();
    private final RequestInterceptor interceptor = config.authRelayInterceptor();

    @AfterEach
    void cleanUp() {
        RequestContextHolder.resetRequestAttributes();
        MDC.clear();
    }

    @Test
    void interceptor_tokenPresent_relaysAuthorization() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, TOKEN);
        setCurrentRequest(request);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(HttpHeaders.AUTHORIZATION)).containsExactly(TOKEN);
    }

    @Test
    void interceptor_tokenMissing_addsNoAuthorization() {
        setCurrentRequest(new MockHttpServletRequest());
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);
    }

    @Test
    void interceptor_acceptLanguagePresent_relaysIt() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, LANGUAGE);
        setCurrentRequest(request);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(HttpHeaders.ACCEPT_LANGUAGE)).containsExactly(LANGUAGE);
    }

    @Test
    void interceptor_acceptLanguageMissing_addsNoAcceptLanguage() {
        setCurrentRequest(new MockHttpServletRequest());
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers()).doesNotContainKey(HttpHeaders.ACCEPT_LANGUAGE);
    }

    @Test
    void interceptor_requestIdInMdc_usesMdcValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID);
        setCurrentRequest(request);
        MDC.put(RequestIdFilter.REQUEST_ID, MDC_REQUEST_ID);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(RequestIdFilter.REQUEST_ID_HEADER)).containsExactly(MDC_REQUEST_ID);
    }

    @Test
    void interceptor_requestIdOnlyInHeader_usesHeaderValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID);
        setCurrentRequest(request);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertThat(template.headers().get(RequestIdFilter.REQUEST_ID_HEADER)).containsExactly(REQUEST_ID);
    }

    @Test
    void interceptor_noRequestContext_createsNewRequestId() {
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        String requestId = template.headers().get(RequestIdFilter.REQUEST_ID_HEADER).iterator().next();
        assertThat(UUID.fromString(requestId)).isNotNull();
        assertThat(template.headers()).doesNotContainKey(HttpHeaders.AUTHORIZATION);
    }

    @Test
    void accountErrorDecoder_returnsAccountErrorDecoder() {
        assertThat(config.accountErrorDecoder()).isInstanceOf(AccountErrorDecoder.class);
    }

    @Test
    void feignLoggerLevel_returnsBasic() {
        assertThat(config.feignLoggerLevel()).isEqualTo(Logger.Level.BASIC);
    }

    private void setCurrentRequest(MockHttpServletRequest request) {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
