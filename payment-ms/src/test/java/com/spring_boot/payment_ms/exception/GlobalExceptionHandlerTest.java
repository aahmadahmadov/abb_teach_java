package com.spring_boot.payment_ms.exception;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spring_boot.payment_ms.config.LanguageLocaleResolver;
import com.spring_boot.payment_ms.dto.response.ErrorResponse;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.idempotency.IdempotencyException;
import feign.Request;
import feign.RetryableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.LOCALES;
import static com.spring_boot.payment_ms.TestData.PAYMENT_ID;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private static final String PATH = "/api/payments";
    private static final String ACCOUNT_NUMBER_PARAM = "accountNumber";

    private final ResourceBundleMessageSource messageSource = messageSource();
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(messageSource, new LanguageLocaleResolver());

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_paymentNotFound_returnsBundleMessageWithArgs(Locale locale) {
        NotFoundException ex = new NotFoundException(ErrorCode.PAYMENT_NOT_FOUND, PAYMENT_ID);

        ResponseEntity<ErrorResponse> result = handler.handleBase(ex, request(locale));

        assertError(result, ErrorCode.PAYMENT_NOT_FOUND, expected(ErrorCode.PAYMENT_NOT_FOUND, locale, ex.getArgs()));
        assertThat(result.getBody().path()).isEqualTo(PATH);
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_currencyMismatch_returnsBundleMessageWithArgs(Locale locale) {
        BadRequestException ex = new BadRequestException(ErrorCode.CURRENCY_MISMATCH, Currency.AZN, Currency.USD);

        ResponseEntity<ErrorResponse> result = handler.handleBase(ex, request(locale));

        assertError(result, ErrorCode.CURRENCY_MISMATCH, expected(ErrorCode.CURRENCY_MISMATCH, locale, ex.getArgs()));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_invalidCursor_returnsBundleMessage(Locale locale) {
        BadRequestException ex = new BadRequestException(ErrorCode.INVALID_CURSOR);

        ResponseEntity<ErrorResponse> result = handler.handleBase(ex, request(locale));

        assertError(result, ErrorCode.INVALID_CURSOR, expected(ErrorCode.INVALID_CURSOR, locale, ex.getArgs()));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_remoteMessage_returnsRemoteMessage(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleBase(new AccountNotFoundException(REMOTE_MESSAGE), request(locale));

        assertError(result, ErrorCode.ACCOUNT_NOT_FOUND, REMOTE_MESSAGE);
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_noRemoteMessage_returnsBundleMessage(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleBase(new UnauthorizedException(ErrorCode.ACCOUNT_UNAUTHORIZED, (String) null), request(locale));

        assertError(result, ErrorCode.ACCOUNT_UNAUTHORIZED, expected(ErrorCode.ACCOUNT_UNAUTHORIZED, locale));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_tokenInvalid_returnsUnauthorized(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleBase(new UnauthorizedException(ErrorCode.TOKEN_INVALID), request(locale));

        assertError(result, ErrorCode.TOKEN_INVALID, expected(ErrorCode.TOKEN_INVALID, locale));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_accessDenied_returnsForbidden(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleBase(new ForbiddenException(ErrorCode.ACCESS_DENIED), request(locale));

        assertError(result, ErrorCode.ACCESS_DENIED, expected(ErrorCode.ACCESS_DENIED, locale));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_idempotencyKeyReused_returnsUnprocessable(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleBase(new IdempotencyException(ErrorCode.IDEMPOTENCY_KEY_REUSED), request(locale));

        assertError(result, ErrorCode.IDEMPOTENCY_KEY_REUSED, expected(ErrorCode.IDEMPOTENCY_KEY_REUSED, locale));
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleBase_circuitOpen_returnsBundleMessage(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleBase(
                new AccountServiceUnavailableException(ErrorCode.ACCOUNT_CIRCUIT_OPEN), request(locale));

        assertError(result, ErrorCode.ACCOUNT_CIRCUIT_OPEN, expected(ErrorCode.ACCOUNT_CIRCUIT_OPEN, locale));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleRetryable_connectionFailed_returnsUnreachable(Locale locale) {
        Request feignRequest = Request.create(Request.HttpMethod.GET, "http://account-ms", Map.of(), null, StandardCharsets.UTF_8, null);
        RetryableException ex = new RetryableException(HttpStatus.SERVICE_UNAVAILABLE.value(), "error-text",
                Request.HttpMethod.GET, (Long) null, feignRequest);

        ResponseEntity<ErrorResponse> result = handler.handleRetryable(ex, request(locale));

        assertError(result, ErrorCode.ACCOUNT_SERVICE_UNREACHABLE, expected(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE, locale));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleMissingParam_noAccountNumber_returnsBadRequestWithParamName(Locale locale) {
        MissingServletRequestParameterException ex = new MissingServletRequestParameterException(ACCOUNT_NUMBER_PARAM, "String");

        ResponseEntity<ErrorResponse> result = handler.handleMissingParam(ex, request(locale));

        assertError(result, ErrorCode.MISSING_PARAMETER, expected(ErrorCode.MISSING_PARAMETER, locale, ACCOUNT_NUMBER_PARAM));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleUnsupportedMediaType_formBody_returnsUnsupportedMediaType(Locale locale) {
        HttpMediaTypeNotSupportedException ex = new HttpMediaTypeNotSupportedException(MediaType.APPLICATION_FORM_URLENCODED, List.of(MediaType.APPLICATION_JSON));

        ResponseEntity<ErrorResponse> result = handler.handleUnsupportedMediaType(ex, request(locale));

        assertError(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE, expected(ErrorCode.UNSUPPORTED_MEDIA_TYPE, locale));
    }

    @Test
    void handleBase_clientError_warnLineHasCodeAndPathButNoArgs() {
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.INFO);

        try {
            handler.handleBase(new BadRequestException(ErrorCode.ACCOUNT_NOT_ACTIVE, ACCOUNT_NUMBER, "BLOCKED"), request(Locale.of("az")));
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(null);
        }

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.WARN);
        assertThat(appender.list.get(0).getFormattedMessage())
                .contains(ErrorCode.ACCOUNT_NOT_ACTIVE.getCode(), PATH)
                .doesNotContain(ACCOUNT_NUMBER);
        assertThat(appender.list.get(0).getThrowableProxy()).isNull();
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleMethodNotSupported_deleteMethod_returnsMethodNotAllowedWithMethod(Locale locale) {
        HttpRequestMethodNotSupportedException ex = new HttpRequestMethodNotSupportedException(HttpMethod.DELETE.name());

        ResponseEntity<ErrorResponse> result = handler.handleMethodNotSupported(ex, request(locale));

        assertError(result, ErrorCode.METHOD_NOT_SUPPORTED, expected(ErrorCode.METHOD_NOT_SUPPORTED, locale, HttpMethod.DELETE.name()));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleNoResource_unknownUrl_returnsNotFoundWithUrl(Locale locale) {
        NoResourceFoundException ex = new NoResourceFoundException(HttpMethod.GET, PATH, "api/unknown");

        ResponseEntity<ErrorResponse> result = handler.handleNoResource(ex, request(locale));

        assertError(result, ErrorCode.URL_NOT_FOUND, expected(ErrorCode.URL_NOT_FOUND, locale, PATH));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleIntegrity_dataIntegrityViolation_returnsConflict(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleIntegrity(new DataIntegrityViolationException("error-text"), request(locale));

        assertError(result, ErrorCode.DATA_INTEGRITY_VIOLATION, expected(ErrorCode.DATA_INTEGRITY_VIOLATION, locale));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleOptimisticLock_versionConflict_returnsConcurrentUpdate(Locale locale) {
        ObjectOptimisticLockingFailureException ex = new ObjectOptimisticLockingFailureException(Payment.class, PAYMENT_ID);

        ResponseEntity<ErrorResponse> result = handler.handleOptimisticLock(ex, request(locale));

        assertError(result, ErrorCode.CONCURRENT_UPDATE, expected(ErrorCode.CONCURRENT_UPDATE, locale));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void handleOther_unexpectedException_returnsInternalError(Locale locale) {
        ResponseEntity<ErrorResponse> result = handler.handleOther(new IllegalStateException("error-text"), request(locale));

        assertError(result, ErrorCode.INTERNAL_ERROR, expected(ErrorCode.INTERNAL_ERROR, locale));
    }

    private MockHttpServletRequest request(Locale locale) {
        MockHttpServletRequest request = new MockHttpServletRequest(HttpMethod.POST.name(), PATH);
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage());
        return request;
    }

    private String expected(ErrorCode errorCode, Locale locale, Object... args) {
        return messageSource.getMessage(errorCode.getMessageKey(), args, locale);
    }

    private void assertError(ResponseEntity<ErrorResponse> result, ErrorCode errorCode, String message) {
        assertThat(result.getStatusCode()).isEqualTo(errorCode.getStatus());
        assertThat(result.getBody().status()).isEqualTo(errorCode.getStatus().value());
        assertThat(result.getBody().code()).isEqualTo(errorCode.getCode());
        assertThat(result.getBody().message()).isEqualTo(message);
        assertThat(result.getBody().errors()).isNull();
    }

    private static ResourceBundleMessageSource messageSource() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setFallbackToSystemLocale(false);
        return messageSource;
    }
}
