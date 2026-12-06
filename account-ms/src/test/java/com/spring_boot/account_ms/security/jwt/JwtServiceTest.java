package com.spring_boot.account_ms.security.jwt;

import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final Long USER_ID = 2L;
    private static final String EMAIL = "aysel@bank.az";
    private static final Duration EXPIRATION = Duration.ofHours(1);

    private final JwtService jwtService = new JwtService(new JwtProperties(TestData.SECRET, EXPIRATION));

    @Test
    void generate_user_tokenHoldsEmailUserIdAndRole() {
        User user = TestData.user(USER_ID, EMAIL, Role.ADMIN);

        Claims claims = jwtService.parse(jwtService.generate(user));

        assertThat(claims.getSubject()).isEqualTo(EMAIL);
        assertThat(claims.get(JwtService.CLAIM_USER_ID, Long.class)).isEqualTo(USER_ID);
        assertThat(claims.get(JwtService.CLAIM_ROLE, String.class)).isEqualTo(Role.ADMIN.name());
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }

    @Test
    void parse_expiredToken_throwsExpiredJwt() {
        JwtService expiredService = new JwtService(new JwtProperties(TestData.SECRET, EXPIRATION.negated()));
        String token = expiredService.generate(TestData.user(USER_ID, EMAIL, Role.USER));

        assertThatThrownBy(() -> jwtService.parse(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void parse_tokenSignedWithOtherKey_throwsJwtException() {
        JwtService otherService = new JwtService(new JwtProperties("b3RoZXItc2VjcmV0LWZvci1hdXRvbWF0ZWQtdGVzdHMtb25seS0wOTg3NjU0MzIx", EXPIRATION));
        String token = otherService.generate(TestData.user(USER_ID, EMAIL, Role.USER));

        assertThatThrownBy(() -> jwtService.parse(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void parse_garbage_throwsJwtException() {
        assertThatThrownBy(() -> jwtService.parse("not-a-token")).isInstanceOf(JwtException.class);
    }
}
