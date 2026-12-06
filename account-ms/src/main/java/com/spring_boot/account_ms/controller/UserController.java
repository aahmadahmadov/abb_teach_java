package com.spring_boot.account_ms.controller;

import com.spring_boot.account_ms.config.ApiErrorCodes;
import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.security.AuthUser;
import com.spring_boot.account_ms.service.UserService;
import com.spring_boot.account_ms.validation.AllowedSortFields;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.data.web.SortDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "User", description = "api.tag.user")
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(operationId = "getCurrentUser", summary = "api.user.me.summary", description = "api.user.me.description")
    @ApiErrorCodes({ErrorCode.USER_NOT_FOUND})
    @GetMapping("/me")
    public UserResponse me(@Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser) {
        return userService.getById(authUser.id());
    }

    @Operation(operationId = "getAllUsers", summary = "api.user.getAll.summary", description = "api.user.getAll.description")
    @ApiErrorCodes({ErrorCode.VALIDATION_ERROR, ErrorCode.ACCESS_DENIED})
    @GetMapping
    public PagedModel<UserResponse> getAll(@ParameterObject @SortDefault(sort = "id") @AllowedSortFields({"id", "email"}) Pageable pageable) {
        return new PagedModel<>(userService.getAll(pageable));
    }
}
