package com.spring_boot.account_ms.controller;

import com.spring_boot.account_ms.config.ApiErrorCodes;
import com.spring_boot.account_ms.dto.request.LoginRequest;
import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.dto.response.LoginResponse;
import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Auth", description = "api.tag.auth")
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(operationId = "registerUser", summary = "api.auth.register.summary", description = "api.auth.register.description")
    @ApiErrorCodes({ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.USER_EMAIL_EXISTS})
    @SecurityRequirements()
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @Operation(operationId = "login", summary = "api.auth.login.summary", description = "api.auth.login.description")
    @ApiErrorCodes({ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.BAD_CREDENTIALS})
    @SecurityRequirements()
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }
}
