package com.spring_boot.account_ms.dto.request;

import com.spring_boot.account_ms.enums.ValidationMessage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record DebitRequest(
        @Schema(description = "api.schema.debitRequest.amount", example = "100.00")
        @NotNull(message = ValidationMessage.Keys.REQUIRED)
        @DecimalMin(value = "0.01", message = ValidationMessage.Keys.MIN)
        @Digits(integer = 17, fraction = 2, message = ValidationMessage.Keys.DIGITS)
        BigDecimal amount,

        @Schema(description = "api.schema.debitRequest.reference", example = "3f2b8c1e-7a4d-4e1b-9c6f-2d8e5a7b9c10")
        @NotBlank(message = ValidationMessage.Keys.REQUIRED)
        @Size(max = 64, message = ValidationMessage.Keys.SIZE_MAX)
        String reference
) {
}
