package com.spring_boot.payment_ms.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaginationPropertiesTest {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;

    private final PaginationProperties properties = new PaginationProperties(DEFAULT_SIZE, MAX_SIZE);

    @Test
    void resolveSize_null_returnsDefaultSize() {
        assertThat(properties.resolveSize(null)).isEqualTo(DEFAULT_SIZE);
    }

    @Test
    void resolveSize_belowMax_returnsRequested() {
        assertThat(properties.resolveSize(5)).isEqualTo(5);
    }

    @Test
    void resolveSize_aboveMax_returnsMax() {
        assertThat(properties.resolveSize(MAX_SIZE + 1)).isEqualTo(MAX_SIZE);
    }
}
