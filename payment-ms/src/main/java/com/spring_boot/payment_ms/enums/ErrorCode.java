package com.spring_boot.payment_ms.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // ===== General: 100-199 =====
    VALIDATION_ERROR("GEN-100", "error.validation", HttpStatus.BAD_REQUEST),
    INTERNAL_ERROR("GEN-101", "error.internal", HttpStatus.INTERNAL_SERVER_ERROR),
    MALFORMED_REQUEST("GEN-102", "error.request.malformed", HttpStatus.BAD_REQUEST),
    TYPE_MISMATCH("GEN-103", "error.request.typeMismatch", HttpStatus.BAD_REQUEST),
    MISSING_PARAMETER("GEN-104", "error.request.missingParam", HttpStatus.BAD_REQUEST),
    METHOD_NOT_SUPPORTED("GEN-105", "error.request.methodNotSupported", HttpStatus.METHOD_NOT_ALLOWED),
    URL_NOT_FOUND("GEN-106", "error.request.urlNotFound", HttpStatus.NOT_FOUND),
    DATA_INTEGRITY_VIOLATION("GEN-107", "error.data.integrity", HttpStatus.CONFLICT),
    CONCURRENT_UPDATE("GEN-108", "error.data.concurrentUpdate", HttpStatus.CONFLICT),
    INVALID_CURSOR("GEN-110", "error.request.invalidCursor", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_MEDIA_TYPE("GEN-111", "error.request.unsupportedMediaType", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    IDEMPOTENCY_KEY_MISSING("GEN-112", "error.idempotency.keyMissing", HttpStatus.BAD_REQUEST),
    IDEMPOTENCY_KEY_INVALID("GEN-113", "error.idempotency.keyInvalid", HttpStatus.BAD_REQUEST),
    IDEMPOTENCY_KEY_REUSED("GEN-114", "error.idempotency.keyReused", HttpStatus.UNPROCESSABLE_CONTENT),
    IDEMPOTENCY_REQUEST_IN_PROGRESS("GEN-115", "error.idempotency.inProgress", HttpStatus.CONFLICT),

    // ===== Auth: 200-299 =====
    UNAUTHORIZED("AUTH-200", "error.auth.unauthorized", HttpStatus.UNAUTHORIZED),
    TOKEN_INVALID("AUTH-203", "error.auth.tokenInvalid", HttpStatus.UNAUTHORIZED),
    ACCESS_DENIED("AUTH-204", "error.auth.accessDenied", HttpStatus.FORBIDDEN),

    // ===== Payment: 500-599 =====
    PAYMENT_NOT_FOUND("PAY-500", "error.payment.notFound", HttpStatus.NOT_FOUND),
    ACCOUNT_NOT_ACTIVE("PAY-501", "error.payment.accountNotActive", HttpStatus.BAD_REQUEST),
    CURRENCY_MISMATCH("PAY-502", "error.payment.currencyMismatch", HttpStatus.BAD_REQUEST),

    // ===== Account-ms client: 600-699 =====
    ACCOUNT_NOT_FOUND("PAY-600", "error.account.notFound", HttpStatus.NOT_FOUND),
    ACCOUNT_UNAUTHORIZED("PAY-601", "error.account.unauthorized", HttpStatus.UNAUTHORIZED),
    ACCOUNT_FORBIDDEN("PAY-602", "error.account.forbidden", HttpStatus.FORBIDDEN),
    ACCOUNT_SERVICE_ERROR("PAY-603", "error.account.serviceError", HttpStatus.SERVICE_UNAVAILABLE),
    ACCOUNT_SERVICE_UNREACHABLE("PAY-604", "error.account.serviceUnreachable", HttpStatus.SERVICE_UNAVAILABLE),
    ACCOUNT_REQUEST_REJECTED("PAY-605", "error.account.requestRejected", HttpStatus.BAD_REQUEST),
    ACCOUNT_CIRCUIT_OPEN("PAY-606", "error.account.circuitOpen", HttpStatus.SERVICE_UNAVAILABLE),
    ACCOUNT_CONFLICT("PAY-607", "error.account.conflict", HttpStatus.CONFLICT);

    private final String code;
    private final String messageKey;
    private final HttpStatus status;
}
