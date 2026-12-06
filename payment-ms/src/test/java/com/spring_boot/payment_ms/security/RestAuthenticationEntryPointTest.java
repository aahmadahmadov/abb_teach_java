package com.spring_boot.payment_ms.security;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.UnauthorizedException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.web.servlet.HandlerExceptionResolver;

import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RestAuthenticationEntryPointTest {

    private final HandlerExceptionResolver resolver = mock(HandlerExceptionResolver.class);
    private final RestAuthenticationEntryPoint entryPoint = new RestAuthenticationEntryPoint(resolver);

    @Test
    void commence_noToken_resolvesUnauthorized() {
        assertThat(resolvedError(new InsufficientAuthenticationException(REMOTE_MESSAGE))).isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void commence_invalidToken_resolvesTokenInvalid() {
        assertThat(resolvedError(new InvalidBearerTokenException(REMOTE_MESSAGE))).isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    private ErrorCode resolvedError(AuthenticationException ex) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        ArgumentCaptor<Exception> resolved = ArgumentCaptor.forClass(Exception.class);

        entryPoint.commence(request, response, ex);

        verify(resolver).resolveException(any(), any(), isNull(), resolved.capture());
        assertThat(resolved.getValue()).isInstanceOf(UnauthorizedException.class);
        return ((UnauthorizedException) resolved.getValue()).getErrorCode();
    }
}
