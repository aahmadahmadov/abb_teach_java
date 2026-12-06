package com.spring_boot.payment_ms.security.jwt;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.spring_boot.payment_ms.enums.Role;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Instant;

@Component
public class ServiceTokenProvider {

    private final JwtEncoder encoder;
    private final JwtProperties props;
    private final String applicationName;

    public ServiceTokenProvider(SecretKey jwtSecretKey, JwtProperties props, @Value("${spring.application.name}") String applicationName) {
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
        this.props = props;
        this.applicationName = applicationName;
    }

    public String bearer() {
        Instant now = Instant.now();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(applicationName)
                .claim(JwtAuthUserConverter.CLAIM_ROLE, Role.SERVICE.name())
                .issuedAt(now)
                .expiresAt(now.plus(props.serviceTokenExpiration()))
                .build();

        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        return OAuth2AccessToken.TokenType.BEARER.getValue() + " " + token;
    }
}
