package com.spring_boot.payment_ms.security.jwt;

import com.spring_boot.payment_ms.enums.Role;
import com.spring_boot.payment_ms.security.AuthUser;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.util.List;

public class JwtAuthUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    public static final String CLAIM_USER_ID = "userId";
    public static final String CLAIM_ROLE = "role";

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Role role = findRole(jwt.getClaimAsString(CLAIM_ROLE));

        Number userId = jwt.getClaim(CLAIM_USER_ID);
        Long id = userId == null ? null : userId.longValue();

        AuthUser authUser = new AuthUser(id, jwt.getSubject(), role);

        List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));

        return new UsernamePasswordAuthenticationToken(authUser, jwt, authorities);
    }

    private Role findRole(String roleName) {
        for (Role role : Role.values()) {
            if (role.name().equals(roleName)) {
                return role;
            }
        }

        throw new InvalidBearerTokenException("Unknown role in token");
    }
}
