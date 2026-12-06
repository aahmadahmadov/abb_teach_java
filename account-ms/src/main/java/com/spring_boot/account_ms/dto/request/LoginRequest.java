package com.spring_boot.account_ms.dto.request;

import com.spring_boot.account_ms.enums.ValidationMessage;
import com.spring_boot.account_ms.logging.LoggingAspect;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.Locale;

public record LoginRequest(
        @Schema(description = "api.schema.loginRequest.email", example = "aysel@bank.az")
        @NotBlank(message = ValidationMessage.Keys.REQUIRED) String email,
        @Schema(description = "api.schema.loginRequest.password", example = "Test1234")
        @NotBlank(message = ValidationMessage.Keys.REQUIRED) String password
) {

    public LoginRequest {
        if (email != null) {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=" + LoggingAspect.MASK + "]";
    }
}
