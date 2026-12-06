package com.spring_boot.payment_ms.client.account.dto;

import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;

import java.math.BigDecimal;

public record AccountResponse(Long id, String accountNumber, Currency currency, BigDecimal balance, AccountStatus status, Long userId) {
}
