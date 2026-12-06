package com.spring_boot.account_ms.dto.response;

import com.spring_boot.account_ms.enums.Role;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record UserResponse(
        @Schema(description = "api.schema.userResponse.id", example = "2")
        Long id,

        @Schema(description = "api.schema.userResponse.firstName", example = "Aysel")
        String firstName,

        @Schema(description = "api.schema.userResponse.lastName", example = "Məmmədova")
        String lastName,

        @Schema(description = "api.schema.userResponse.email", example = "aysel@bank.az")
        String email,

        @Schema(description = "api.schema.userResponse.role", example = "USER")
        Role role,

        @Schema(description = "api.schema.userResponse.createdAt", example = "2026-12-01T10:15:30")
        LocalDateTime createdAt
) {
}
