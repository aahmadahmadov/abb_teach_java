package com.spring_boot.payment_ms.job;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("payment.jobs.expiry")
public record PaymentExpiryProperties(Duration expireAfter, int batchSize) {
}
