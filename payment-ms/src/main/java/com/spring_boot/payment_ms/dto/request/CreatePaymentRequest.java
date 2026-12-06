package com.spring_boot.payment_ms.dto.request;

import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ValidationMessage;
import com.spring_boot.payment_ms.validation.AzAccountNumber;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "api.schema.createPaymentRequest")
public record CreatePaymentRequest(

        @Schema(description = "api.schema.createPaymentRequest.accountNumber", example = "AZ0000000000000001")
        @NotBlank(message = ValidationMessage.Keys.REQUIRED)
        @AzAccountNumber
        String accountNumber,

        @Schema(description = "api.schema.createPaymentRequest.amount", example = "25.50")
        @NotNull(message = ValidationMessage.Keys.REQUIRED)
        @DecimalMin(value = "0.01", message = ValidationMessage.Keys.MIN)
        @Digits(integer = 17, fraction = 2, message = ValidationMessage.Keys.DIGITS)
        BigDecimal amount,

        @Schema(description = "api.schema.createPaymentRequest.currency", example = "AZN")
        @NotNull(message = ValidationMessage.Keys.REQUIRED)
        Currency currency,

        @Schema(description = "api.schema.createPaymentRequest.description", example = "Mobil operator")
        @Size(max = 255, message = ValidationMessage.Keys.SIZE_MAX)
        String description
) {
}
