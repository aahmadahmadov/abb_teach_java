package com.spring_boot.account_ms.dto.request;

import com.spring_boot.account_ms.enums.ValidationMessage;
import com.spring_boot.account_ms.logging.LoggingAspect;
import com.spring_boot.account_ms.validation.StrongPassword;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record RegisterRequest(
        @NotBlank(message = ValidationMessage.Keys.REQUIRED)
        @Size(max = 50, message = ValidationMessage.Keys.SIZE_MAX)
        @Schema(description = "api.schema.registerRequest.firstName", example = "Aysel")
        String firstName,

        @NotBlank(message = ValidationMessage.Keys.REQUIRED)
        @Size(max = 50, message = ValidationMessage.Keys.SIZE_MAX)
        @Schema(description = "api.schema.registerRequest.lastName", example = "Məmmədova")
        String lastName,

        @NotBlank(message = ValidationMessage.Keys.REQUIRED)
        @Email(message = ValidationMessage.Keys.EMAIL)
        @Size(max = 100, message = ValidationMessage.Keys.SIZE_MAX)
        @Schema(description = "api.schema.registerRequest.email", example = "new.user@bank.az")
        String email,

        @NotBlank(message = ValidationMessage.Keys.REQUIRED)
        @Size(min = 8, max = 72, message = ValidationMessage.Keys.SIZE_RANGE)
        @StrongPassword
        @Schema(description = "api.schema.registerRequest.password", example = "Test1234")
        String password
) {

    public RegisterRequest {
        if (email != null) {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public String toString() {
        return "RegisterRequest[firstName=" + firstName + ", lastName=" + lastName + ", email=" + email
                + ", password=" + LoggingAspect.MASK + "]";
    }
}
