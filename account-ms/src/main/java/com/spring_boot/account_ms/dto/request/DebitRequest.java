package com.spring_boot.account_ms.dto.request;

import com.spring_boot.account_ms.enums.ValidationMessage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record DebitRequest(
        @Schema(description = "api.schema.debitRequest.amount", example = "100.00")
        @NotNull(message = ValidationMessage.Keys.REQUIRED)
        @DecimalMin(value = "0.01", message = ValidationMessage.Keys.MIN)
        @Digits(integer = 17, fraction = 2, message = ValidationMessage.Keys.DIGITS)
        BigDecimal amount
) {

    public static final String MIN_AMOUNT = "0.01";
}
