package com.spring_boot.payment_ms.client;

import java.math.BigDecimal;

public record DebitRequest(BigDecimal amount) {
}
