package com.spring_boot.account_ms.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Map;

@Schema(description = "api.schema.errorResponse")
public record ErrorResponse(
        @Schema(description = "api.schema.errorResponse.status", example = "404")
        int status,

        @Schema(description = "api.schema.errorResponse.code", example = "ACC-400")
        String code,

        @Schema(description = "api.schema.errorResponse.message", example = "api.schema.errorResponse.message.example")
        String message,

        @Schema(description = "api.schema.errorResponse.errors")
        @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, String> errors,

        @Schema(description = "api.schema.errorResponse.requestId", example = "test-12345678")
        String requestId,

        @Schema(description = "api.schema.errorResponse.timestamp", example = "2026-12-01T10:15:30")
        LocalDateTime timestamp,

        @Schema(description = "api.schema.errorResponse.path", example = "/api/accounts/by-number/AZ0000000000000099")
        String path
) {
}
