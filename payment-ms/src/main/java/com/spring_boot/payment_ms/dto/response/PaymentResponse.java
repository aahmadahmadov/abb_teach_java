package com.spring_boot.payment_ms.dto.response;

import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "api.schema.payment")
public record PaymentResponse(

        @Schema(description = "api.schema.payment.id", example = "21")
        Long id,

        @Schema(description = "api.schema.payment.accountId", example = "1")
        Long accountId,

        @Schema(description = "api.schema.payment.accountNumber", example = "AZ0000000000000001")
        String accountNumber,

        @Schema(description = "api.schema.payment.amount", example = "25.50")
        BigDecimal amount,

        @Schema(description = "api.schema.payment.currency", example = "AZN")
        Currency currency,

        @Schema(description = "api.schema.payment.description", example = "Mobil operator")
        String description,

        @Schema(description = "api.schema.payment.status", example = "COMPLETED")
        PaymentStatus status,

        @Schema(description = "api.schema.payment.createdAt", example = "2026-12-06T10:15:30")
        LocalDateTime createdAt
) {
}
