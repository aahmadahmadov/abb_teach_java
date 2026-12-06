package com.spring_boot.payment_ms.security;

import com.spring_boot.payment_ms.enums.Role;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserMdcFilterTest {

    private static final String EMAIL = "user@bank.az";
    private static final String SERVICE_NAME = "account-ms";

    private final UserMdcFilter filter = new UserMdcFilter();
    private final AtomicReference<String> userIdInChain = new AtomicReference<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void doFilter_authenticatedUser_putsUserIdForChainAndRemovesAfter() throws Exception {
        authenticate(new AuthUser(USER_ID, EMAIL, Role.USER));

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), recordingChain());

        assertThat(userIdInChain.get()).isEqualTo(String.valueOf(USER_ID));
        assertThat(MDC.get(UserMdcFilter.USER_ID)).isNull();
    }

    @Test
    void doFilter_serviceTokenWithoutUserId_putsServiceNameInsteadOfNull() throws Exception {
        authenticate(new AuthUser(null, SERVICE_NAME, Role.SERVICE));

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), recordingChain());

        assertThat(userIdInChain.get()).isEqualTo(SERVICE_NAME);
        assertThat(MDC.get(UserMdcFilter.USER_ID)).isNull();
    }

    @Test
    void doFilter_noAuthentication_leavesUserIdEmpty() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), recordingChain());

        assertThat(userIdInChain.get()).isNull();
        assertThat(MDC.get(UserMdcFilter.USER_ID)).isNull();
    }

    @Test
    void doFilter_principalNotAuthUser_leavesUserIdEmpty() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(EMAIL, null, List.of()));

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), recordingChain());

        assertThat(userIdInChain.get()).isNull();
    }

    @Test
    void doFilter_chainThrows_stillRemovesUserId() {
        authenticate(new AuthUser(USER_ID, EMAIL, Role.USER));
        IllegalStateException error = new IllegalStateException(EMAIL);

        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest request, ServletResponse response) {
                throw error;
            }
        })).isSameAs(error);

        assertThat(MDC.get(UserMdcFilter.USER_ID)).isNull();
    }

    private void authenticate(AuthUser authUser) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(authUser, null, List.of()));
    }

    private MockFilterChain recordingChain() {
        return new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest request, ServletResponse response) {
                userIdInChain.set(MDC.get(UserMdcFilter.USER_ID));
            }
        };
    }
}
