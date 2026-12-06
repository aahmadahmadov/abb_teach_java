package com.spring_boot.payment_ms.security.jwt;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("jwt")
public record JwtProperties(String secret, Duration serviceTokenExpiration) {
}
