package com.spring_boot.account_ms.enums;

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
    UNSUPPORTED_MEDIA_TYPE("GEN-111", "error.request.unsupportedMediaType", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    IDEMPOTENCY_KEY_MISSING("GEN-112", "error.idempotency.keyMissing", HttpStatus.BAD_REQUEST),
    IDEMPOTENCY_KEY_INVALID("GEN-113", "error.idempotency.keyInvalid", HttpStatus.BAD_REQUEST),
    IDEMPOTENCY_KEY_REUSED("GEN-114", "error.idempotency.keyReused", HttpStatus.UNPROCESSABLE_CONTENT),
    IDEMPOTENCY_REQUEST_IN_PROGRESS("GEN-115", "error.idempotency.inProgress", HttpStatus.CONFLICT),

    // ===== Auth: 200-299 =====
    UNAUTHORIZED("AUTH-200", "error.auth.unauthorized", HttpStatus.UNAUTHORIZED),
    BAD_CREDENTIALS("AUTH-201", "error.auth.badCredentials", HttpStatus.UNAUTHORIZED),
    TOKEN_EXPIRED("AUTH-202", "error.auth.tokenExpired", HttpStatus.UNAUTHORIZED),
    TOKEN_INVALID("AUTH-203", "error.auth.tokenInvalid", HttpStatus.UNAUTHORIZED),
    ACCESS_DENIED("AUTH-204", "error.auth.accessDenied", HttpStatus.FORBIDDEN),

    // ===== User: 300-399 =====
    USER_NOT_FOUND("USR-300", "error.user.notFound", HttpStatus.NOT_FOUND),
    USER_EMAIL_EXISTS("USR-301", "error.user.emailExists", HttpStatus.CONFLICT),

    // ===== Account: 400-499 =====
    ACCOUNT_NOT_FOUND("ACC-400", "error.account.notFound", HttpStatus.NOT_FOUND),
    ACCOUNT_ACCESS_DENIED("ACC-401", "error.account.accessDenied", HttpStatus.FORBIDDEN),
    ACCOUNT_NOT_ACTIVE("ACC-402", "error.account.notActive", HttpStatus.BAD_REQUEST),
    INSUFFICIENT_BALANCE("ACC-403", "error.account.insufficientBalance", HttpStatus.BAD_REQUEST),
    DEBIT_REFERENCE_CONFLICT("ACC-404", "error.account.debitReferenceConflict", HttpStatus.CONFLICT),
    DEBIT_REFERENCE_CLOSED("ACC-405", "error.account.debitReferenceClosed", HttpStatus.CONFLICT);

    private final String code;
    private final String messageKey;
    private final HttpStatus status;
}
