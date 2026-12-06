package com.spring_boot.account_ms.security.jwt;

import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.exception.UnauthorizedException;
import com.spring_boot.account_ms.security.AuthUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    private static final Long USER_ID = 2L;
    private static final String EMAIL = "aysel@bank.az";
    private static final String SERVICE_NAME = "payment-ms";
    private static final Duration EXPIRATION = Duration.ofHours(1);
    private static final String BEARER_PREFIX = JwtService.BEARER + " ";

    private final JwtService jwtService = new JwtService(new JwtProperties(TestData.SECRET, EXPIRATION));

    @Mock
    private HandlerExceptionResolver resolver;

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void doFilter_noHeader_continuesWithoutAuthentication() throws Exception {
        filter().doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void doFilter_notBearerHeader_continuesWithoutAuthentication() throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz");

        filter().doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void doFilter_validToken_putsAuthUserWithRoleIntoContext() throws Exception {
        String token = jwtService.generate(TestData.user(USER_ID, EMAIL, Role.ADMIN));
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token);
        AuthUser expected = new AuthUser(USER_ID, EMAIL, Role.ADMIN);

        filter().doFilter(request, response, chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication.getPrincipal()).isEqualTo(expected);
        assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("ROLE_" + Role.ADMIN.name());
        assertThat(chain.getRequest()).isSameAs(request);
        verify(resolver, never()).resolveException(any(), any(), any(), any());
    }

    @Test
    void doFilter_validToken_putsUserIdIntoMdcAndRemovesItAfterChain() throws Exception {
        String token = jwtService.generate(TestData.user(USER_ID, EMAIL, Role.USER));
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token);
        AtomicReference<String> userIdInChain = new AtomicReference<>();

        filter().doFilter(request, response, (req, res) -> userIdInChain.set(MDC.get(JwtAuthenticationFilter.USER_ID)));

        assertThat(userIdInChain.get()).isEqualTo(String.valueOf(USER_ID));
        assertThat(MDC.get(JwtAuthenticationFilter.USER_ID)).isNull();
    }

    @Test
    void doFilter_serviceTokenWithoutUserId_putsServiceNameIntoMdc() throws Exception {
        String token = jwtService.generate(TestData.user(null, SERVICE_NAME, Role.SERVICE));
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token);
        AtomicReference<String> userIdInChain = new AtomicReference<>();

        filter().doFilter(request, response, (req, res) -> userIdInChain.set(MDC.get(JwtAuthenticationFilter.USER_ID)));

        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isEqualTo(new AuthUser(null, SERVICE_NAME, Role.SERVICE));
        assertThat(userIdInChain.get()).isEqualTo(SERVICE_NAME);
        assertThat(MDC.get(JwtAuthenticationFilter.USER_ID)).isNull();
    }

    @Test
    void doFilter_publicPathWithBadToken_skipsFilter() throws Exception {
        request.setRequestURI("/api/auth/login");
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + "not-a-token");

        filter().doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        verify(resolver, never()).resolveException(any(), any(), any(), any());
    }

    @Test
    void doFilter_expiredToken_delegatesTokenExpiredAndStopsChain() throws Exception {
        JwtService expiredService = new JwtService(new JwtProperties(TestData.SECRET, EXPIRATION.negated()));
        String token = expiredService.generate(TestData.user(USER_ID, EMAIL, Role.USER));
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token);

        filter().doFilter(request, response, chain);

        assertThat(resolvedErrorCode()).isEqualTo(ErrorCode.TOKEN_EXPIRED);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void doFilter_invalidToken_delegatesTokenInvalidAndStopsChain() throws Exception {
        request.addHeader(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + "not-a-token");

        filter().doFilter(request, response, chain);

        assertThat(resolvedErrorCode()).isEqualTo(ErrorCode.TOKEN_INVALID);
        assertThat(chain.getRequest()).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private JwtAuthenticationFilter filter() {
        return new JwtAuthenticationFilter(jwtService, resolver);
    }

    private ErrorCode resolvedErrorCode() {
        ArgumentCaptor<Exception> captor = ArgumentCaptor.forClass(Exception.class);
        verify(resolver).resolveException(eq(request), eq(response), isNull(), captor.capture());
        return ((UnauthorizedException) captor.getValue()).getErrorCode();
    }
}
