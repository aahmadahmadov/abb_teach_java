package com.spring_boot.account_ms.controller;

import com.spring_boot.account_ms.config.ApiErrorCodes;
import com.spring_boot.account_ms.dto.request.CreateAccountRequest;
import com.spring_boot.account_ms.dto.request.DebitRequest;
import com.spring_boot.account_ms.dto.response.AccountResponse;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.idempotency.Idempotent;
import com.spring_boot.account_ms.security.AuthUser;
import com.spring_boot.account_ms.service.AccountService;
import com.spring_boot.account_ms.validation.AzAccountNumber;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "Account", description = "api.tag.account")
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {

    private static final String ACCOUNT_NUMBER_EXAMPLE = "AZ0000000000000001";

    private final AccountService accountService;

    @Operation(operationId = "createAccount", summary = "api.account.create.summary", description = "api.account.create.description")
    @ApiErrorCodes({ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNSUPPORTED_MEDIA_TYPE})
    @Idempotent
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser,
                                  @Valid @RequestBody CreateAccountRequest request) {
        return accountService.create(authUser.id(), request);
    }

    @Operation(operationId = "getMyAccounts", summary = "api.account.getMy.summary", description = "api.account.getMy.description")
    @GetMapping("/my")
    public List<AccountResponse> getMy(@Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser) {
        return accountService.getMy(authUser.id());
    }

    @Operation(operationId = "getAccountByNumber", summary = "api.account.getByNumber.summary", description = "api.account.getByNumber.description")
    @ApiErrorCodes({ErrorCode.VALIDATION_ERROR, ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.ACCOUNT_ACCESS_DENIED})
    @GetMapping("/by-number/{accountNumber}")
    public AccountResponse getByAccountNumber(@Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser,
                                              @Parameter(description = "api.param.accountNumber", example = ACCOUNT_NUMBER_EXAMPLE)
                                              @PathVariable @AzAccountNumber String accountNumber) {
        return accountService.getByAccountNumber(accountNumber, authUser);
    }

    @Operation(operationId = "debitAccount", summary = "api.account.debit.summary", description = "api.account.debit.description")
    @ApiErrorCodes({ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNSUPPORTED_MEDIA_TYPE,
            ErrorCode.ACCOUNT_NOT_ACTIVE, ErrorCode.INSUFFICIENT_BALANCE, ErrorCode.ACCESS_DENIED,
            ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.DEBIT_REFERENCE_CONFLICT, ErrorCode.DEBIT_REFERENCE_CLOSED})
    @PostMapping("/by-number/{accountNumber}/debit")
    public AccountResponse debit(@Parameter(description = "api.param.accountNumber", example = ACCOUNT_NUMBER_EXAMPLE)
                                 @PathVariable @AzAccountNumber String accountNumber,
                                 @Valid @RequestBody DebitRequest request) {
        return accountService.debit(accountNumber, request);
    }

    @Operation(operationId = "reverseDebit", summary = "api.account.reverse.summary", description = "api.account.reverse.description")
    @ApiErrorCodes({ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNSUPPORTED_MEDIA_TYPE,
            ErrorCode.ACCESS_DENIED, ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.DEBIT_REFERENCE_CONFLICT})
    @PostMapping("/by-number/{accountNumber}/reverse")
    public AccountResponse reverse(@Parameter(description = "api.param.accountNumber", example = ACCOUNT_NUMBER_EXAMPLE)
                                   @PathVariable @AzAccountNumber String accountNumber,
                                   @Valid @RequestBody DebitRequest request) {
        return accountService.reverse(accountNumber, request);
    }
}
