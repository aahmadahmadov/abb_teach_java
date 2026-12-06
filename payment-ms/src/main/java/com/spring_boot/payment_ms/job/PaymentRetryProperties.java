package com.spring_boot.payment_ms.job;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("payment.jobs.retry")
public record PaymentRetryProperties(Duration retryAfter, int batchSize) {
}
