package com.spring_boot.payment_ms.client.account.dto;

import java.math.BigDecimal;

public record DebitRequest(BigDecimal amount, String reference) {
}
