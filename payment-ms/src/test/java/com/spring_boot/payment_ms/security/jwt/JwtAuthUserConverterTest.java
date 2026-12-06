package com.spring_boot.payment_ms.security.jwt;

import com.spring_boot.payment_ms.enums.Role;
import com.spring_boot.payment_ms.security.AuthUser;
import com.spring_boot.payment_ms.security.UserMdcFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JoseHeaderNames;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAuthUserConverterTest {

    private static final String EMAIL = "user@bank.az";
    private static final String TOKEN_VALUE = "token-value";
    private static final String UNKNOWN_ROLE = "SUPERUSER";
    private static final String ROLE_PREFIX = "ROLE_";

    private final JwtAuthUserConverter converter = new JwtAuthUserConverter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void convert_userToken_returnsAuthUserWithIdAndRoleAndLeavesMdcEmpty() {
        Jwt jwt = jwt(Role.USER.name()).claim(JwtAuthUserConverter.CLAIM_USER_ID, USER_ID).build();

        AbstractAuthenticationToken result = converter.convert(jwt);

        assertThat(result.getPrincipal()).isEqualTo(new AuthUser(USER_ID, EMAIL, Role.USER));
        assertThat(result.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly(ROLE_PREFIX + Role.USER.name());
        assertThat(MDC.get(UserMdcFilter.USER_ID)).isNull();
    }

    @Test
    void convert_serviceTokenWithoutUserId_returnsAuthUserWithoutId() {
        Jwt jwt = jwt(Role.SERVICE.name()).build();

        AbstractAuthenticationToken result = converter.convert(jwt);

        assertThat(result.getPrincipal()).isEqualTo(new AuthUser(null, EMAIL, Role.SERVICE));
        assertThat(result.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly(ROLE_PREFIX + Role.SERVICE.name());
    }

    @Test
    void convert_unknownRole_throwsInvalidBearerToken() {
        Jwt jwt = jwt(UNKNOWN_ROLE).claim(JwtAuthUserConverter.CLAIM_USER_ID, USER_ID).build();

        assertThatThrownBy(() -> converter.convert(jwt)).isInstanceOf(InvalidBearerTokenException.class);
    }

    @Test
    void convert_noRole_throwsInvalidBearerToken() {
        Jwt jwt = Jwt.withTokenValue(TOKEN_VALUE).header(JoseHeaderNames.ALG, MacAlgorithm.HS256.getName()).subject(EMAIL).build();

        assertThatThrownBy(() -> converter.convert(jwt)).isInstanceOf(InvalidBearerTokenException.class);
    }

    private Jwt.Builder jwt(String role) {
        return Jwt.withTokenValue(TOKEN_VALUE)
                .header(JoseHeaderNames.ALG, MacAlgorithm.HS256.getName())
                .subject(EMAIL)
                .claim(JwtAuthUserConverter.CLAIM_ROLE, role);
    }
}
