package com.spring_boot.payment_ms.logging;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static com.spring_boot.payment_ms.TestData.REQUEST_ID;
import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {

    private static final String INVALID_REQUEST_ID = "bad id!";

    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void doFilter_validHeader_keepsIdInMdcAndResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, REQUEST_ID);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> idInChain = new AtomicReference<>();

        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                idInChain.set(MDC.get(RequestIdFilter.REQUEST_ID));
            }
        });

        assertThat(idInChain.get()).isEqualTo(REQUEST_ID);
        assertThat(response.getHeader(RequestIdFilter.REQUEST_ID_HEADER)).isEqualTo(REQUEST_ID);
        assertThat(MDC.get(RequestIdFilter.REQUEST_ID)).isNull();
    }

    @Test
    void doFilter_noHeader_createsUuid() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String requestId = response.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(UUID.fromString(requestId)).isNotNull();
    }

    @Test
    void doFilter_invalidHeader_createsUuid() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, INVALID_REQUEST_ID);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String requestId = response.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(requestId).isNotEqualTo(INVALID_REQUEST_ID);
        assertThat(UUID.fromString(requestId)).isNotNull();
    }
}
