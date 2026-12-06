package com.spring_boot.payment_ms.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Map;

@Schema(description = "api.schema.error")
public record ErrorResponse(

        @Schema(description = "api.schema.error.status", example = "404")
        int status,

        @Schema(description = "api.schema.error.code", example = "PAY-500")
        String code,

        @Schema(description = "api.schema.error.message", example = "api.schema.error.message.example")
        String message,

        @Schema(description = "api.schema.error.errors", example = "api.schema.error.errors.example")
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        Map<String, String> errors,

        @Schema(description = "api.schema.error.requestId", example = "test-12345678")
        String requestId,

        @Schema(description = "api.schema.error.timestamp", example = "2026-12-06T10:15:30")
        LocalDateTime timestamp,

        @Schema(description = "api.schema.error.path", example = "/api/payments/99999")
        String path
) {
}
