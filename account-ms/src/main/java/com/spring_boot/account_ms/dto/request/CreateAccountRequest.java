package com.spring_boot.account_ms.dto.request;

import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.ValidationMessage;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record CreateAccountRequest(
        @Schema(description = "api.schema.createAccountRequest.currency", example = "AZN")
        @NotNull(message = ValidationMessage.Keys.REQUIRED) Currency currency
) {
}
