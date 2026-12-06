package com.spring_boot.payment_ms.controller;

import com.spring_boot.payment_ms.config.ApiErrorCodes;
import com.spring_boot.payment_ms.dto.request.CreatePaymentRequest;
import com.spring_boot.payment_ms.dto.response.CursorPageResponse;
import com.spring_boot.payment_ms.dto.response.PaymentResponse;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.enums.ValidationMessage;
import com.spring_boot.payment_ms.idempotency.Idempotent;
import com.spring_boot.payment_ms.security.AuthUser;
import com.spring_boot.payment_ms.service.PaymentService;
import com.spring_boot.payment_ms.validation.AzAccountNumber;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_CIRCUIT_OPEN;
import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_FORBIDDEN;
import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_NOT_ACTIVE;
import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_NOT_FOUND;
import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_REQUEST_REJECTED;
import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_SERVICE_ERROR;
import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_SERVICE_UNREACHABLE;
import static com.spring_boot.payment_ms.enums.ErrorCode.ACCOUNT_UNAUTHORIZED;
import static com.spring_boot.payment_ms.enums.ErrorCode.CURRENCY_MISMATCH;
import static com.spring_boot.payment_ms.enums.ErrorCode.INVALID_CURSOR;
import static com.spring_boot.payment_ms.enums.ErrorCode.MALFORMED_REQUEST;
import static com.spring_boot.payment_ms.enums.ErrorCode.MISSING_PARAMETER;
import static com.spring_boot.payment_ms.enums.ErrorCode.PAYMENT_NOT_FOUND;
import static com.spring_boot.payment_ms.enums.ErrorCode.TYPE_MISMATCH;
import static com.spring_boot.payment_ms.enums.ErrorCode.UNSUPPORTED_MEDIA_TYPE;
import static com.spring_boot.payment_ms.enums.ErrorCode.VALIDATION_ERROR;

@RestController
@Tag(name = "Payment", description = "api.tag.payment")
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @Operation(operationId = "createPayment", summary = "api.payment.create.summary", description = "api.payment.create.description")
    @ApiErrorCodes({VALIDATION_ERROR, MALFORMED_REQUEST, UNSUPPORTED_MEDIA_TYPE, ACCOUNT_NOT_ACTIVE, CURRENCY_MISMATCH,
            ACCOUNT_REQUEST_REJECTED, ACCOUNT_UNAUTHORIZED, ACCOUNT_FORBIDDEN, ACCOUNT_NOT_FOUND,
            ACCOUNT_SERVICE_ERROR, ACCOUNT_SERVICE_UNREACHABLE, ACCOUNT_CIRCUIT_OPEN})
    @ApiResponse(responseCode = "201", description = "api.payment.create.created")
    @ApiResponse(responseCode = "202", description = "api.payment.create.accepted")
    @Idempotent
    @PostMapping
    public ResponseEntity<PaymentResponse> create(@Valid @RequestBody CreatePaymentRequest request) {
        PaymentResponse response = paymentService.create(request);

        if (response.status() == PaymentStatus.PENDING) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(operationId = "getPaymentById", summary = "api.payment.getById.summary", description = "api.payment.getById.description")
    @ApiErrorCodes({TYPE_MISMATCH, PAYMENT_NOT_FOUND})
    @GetMapping("/{id}")
    public PaymentResponse getById(@Parameter(description = "api.param.id", example = "1") @PathVariable Long id,
                                   @Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser) {
        return paymentService.getById(id, authUser);
    }

    @Operation(operationId = "getPaymentsByAccountNumber", summary = "api.payment.list.summary", description = "api.payment.list.description")
    @ApiErrorCodes({VALIDATION_ERROR, MISSING_PARAMETER, TYPE_MISMATCH, INVALID_CURSOR})
    @GetMapping
    public CursorPageResponse<PaymentResponse> getByAccountNumber(
            @Parameter(description = "api.param.accountNumber", example = "AZ0000000000000001") @RequestParam @AzAccountNumber String accountNumber,
            @Parameter(description = "api.param.cursor", example = "MTQ") @RequestParam(required = false) String cursor,
            @Parameter(description = "api.param.size") @RequestParam(required = false) @Positive(message = ValidationMessage.Keys.POSITIVE) Integer size,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser) {

        return paymentService.getByAccountNumber(accountNumber, cursor, size, authUser);
    }
}
