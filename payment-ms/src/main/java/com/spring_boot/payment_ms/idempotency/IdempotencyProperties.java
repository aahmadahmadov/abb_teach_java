package com.spring_boot.payment_ms.idempotency;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("idempotency")
public record IdempotencyProperties(Duration ttl) {
}
