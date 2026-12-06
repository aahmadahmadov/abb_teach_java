package com.spring_boot.payment_ms.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("payment.pagination")
public record PaginationProperties(int defaultSize, int maxSize) {

    public int resolveSize(Integer requested) {
        if (requested == null) {
            return defaultSize;
        }

        return Math.min(requested, maxSize);
    }
}
