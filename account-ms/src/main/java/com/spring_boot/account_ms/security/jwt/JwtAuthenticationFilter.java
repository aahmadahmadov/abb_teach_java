package com.spring_boot.account_ms.security.jwt;

import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.exception.UnauthorizedException;
import com.spring_boot.account_ms.security.AuthUser;
import com.spring_boot.account_ms.security.SecurityConfig;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String USER_ID = "userId";

    private static final String BEARER_PREFIX = JwtService.BEARER + " ";
    private static final RequestMatcher PUBLIC_PATHS = publicPaths();

    private final JwtService jwtService;
    private final HandlerExceptionResolver resolver;

    public JwtAuthenticationFilter(JwtService jwtService,
                                   @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        this.jwtService = jwtService;
        this.resolver = resolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return PUBLIC_PATHS.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }

        try {
            Claims claims = jwtService.parse(header.substring(BEARER_PREFIX.length()));

            Role role = Role.valueOf(claims.get(JwtService.CLAIM_ROLE, String.class));
            AuthUser authUser = new AuthUser(claims.get(JwtService.CLAIM_USER_ID, Long.class), claims.getSubject(), role);

            List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));

            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(authUser, null, authorities));

            MDC.put(USER_ID, authUser.id() != null ? String.valueOf(authUser.id()) : authUser.email());
        } catch (ExpiredJwtException e) {
            fail(request, response, new UnauthorizedException(ErrorCode.TOKEN_EXPIRED));
            return;
        } catch (JwtException | IllegalArgumentException e) {
            fail(request, response, new UnauthorizedException(ErrorCode.TOKEN_INVALID));
            return;
        }

        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(USER_ID);
        }
    }

    private static RequestMatcher publicPaths() {
        List<RequestMatcher> matchers = new ArrayList<>();

        for (String path : SecurityConfig.PUBLIC_PATHS) {
            matchers.add(PathPatternRequestMatcher.withDefaults().matcher(path));
        }

        return new OrRequestMatcher(matchers);
    }

    private void fail(HttpServletRequest request, HttpServletResponse response, Exception ex) {
        SecurityContextHolder.clearContext();
        resolver.resolveException(request, response, null, ex);
    }
}
