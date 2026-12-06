package com.spring_boot.account_ms.dto.response;

import com.spring_boot.account_ms.logging.LoggingAspect;
import io.swagger.v3.oas.annotations.media.Schema;

public record LoginResponse(
        @Schema(description = "api.schema.loginResponse.accessToken", example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJheXNlbEBiYW5rLmF6In0.signature")
        String accessToken,

        @Schema(description = "api.schema.loginResponse.tokenType", example = "Bearer")
        String tokenType,

        @Schema(description = "api.schema.loginResponse.expiresIn", example = "3600")
        long expiresIn
) {

    @Override
    public String toString() {
        return "LoginResponse[accessToken=" + LoggingAspect.MASK + ", tokenType=" + tokenType + ", expiresIn=" + expiresIn + "]";
    }
}
