package com.spring_boot.account_ms.logging;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {

    private static final String VALID_ID = "test-12345678";
    private static final String INVALID_ID = "bad id with spaces";

    private final RequestIdFilter filter = new RequestIdFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicReference<String> idInChain = new AtomicReference<>();
    private final FilterChain chain = (req, res) -> idInChain.set(MDC.get(RequestIdFilter.REQUEST_ID));

    @Test
    void doFilter_validHeader_keepsIdInMdcAndResponse() throws Exception {
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, VALID_ID);

        filter.doFilter(request, response, chain);

        assertThat(idInChain.get()).isEqualTo(VALID_ID);
        assertThat(response.getHeader(RequestIdFilter.REQUEST_ID_HEADER)).isEqualTo(VALID_ID);
        assertThat(MDC.get(RequestIdFilter.REQUEST_ID)).isNull();
    }

    @Test
    void doFilter_invalidHeader_generatesUuid() throws Exception {
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, INVALID_ID);

        filter.doFilter(request, response, chain);

        String generated = response.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(generated).isNotEqualTo(INVALID_ID);
        assertThat(UUID.fromString(generated).toString()).isEqualTo(generated);
        assertThat(idInChain.get()).isEqualTo(generated);
    }

    @Test
    void doFilter_noHeader_generatesUuidAndClearsMdc() throws Exception {
        filter.doFilter(request, response, chain);

        String generated = response.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(UUID.fromString(generated).toString()).isEqualTo(generated);
        assertThat(MDC.get(RequestIdFilter.REQUEST_ID)).isNull();
    }
}
