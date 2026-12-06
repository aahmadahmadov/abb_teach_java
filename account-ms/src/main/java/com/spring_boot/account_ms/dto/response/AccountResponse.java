package com.spring_boot.account_ms.dto.response;

import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

public record AccountResponse(
        @Schema(description = "api.schema.accountResponse.id", example = "1")
        Long id,

        @Schema(description = "api.schema.accountResponse.accountNumber", example = "AZ0000000000000001")
        String accountNumber,

        @Schema(description = "api.schema.accountResponse.currency", example = "AZN")
        Currency currency,

        @Schema(description = "api.schema.accountResponse.balance", example = "1500.00")
        BigDecimal balance,

        @Schema(description = "api.schema.accountResponse.status", example = "ACTIVE")
        AccountStatus status,

        @Schema(description = "api.schema.accountResponse.userId", example = "2")
        Long userId
) {
}
