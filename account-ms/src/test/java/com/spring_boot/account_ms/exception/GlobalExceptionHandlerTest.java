package com.spring_boot.account_ms.exception;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.config.LanguageLocaleResolver;
import com.spring_boot.account_ms.dto.response.ErrorResponse;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.logging.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private static final String PATH = "/api/accounts/by-number/AZ0000000000000099";
    private static final String NUMBER = "AZ0000000000000099";
    private static final String OBJECT_NAME = "debitRequest";
    private static final String FIELD = "amount";
    private static final String FIELD_MESSAGE = "field-message";
    private static final String PARAM = "page";
    private static final String BAD_VALUE = "abc";
    private static final String DETAIL = "detail";
    private static final String EMAIL = "aysel@bank.az";
    private static final String REQUEST_ID = "test-12345678";

    private final ResourceBundleMessageSource messageSource = messageSource();
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(messageSource, new LanguageLocaleResolver());
    private final MockHttpServletRequest request = new MockHttpServletRequest(HttpMethod.GET.name(), PATH);

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void handleBase_notFound_returnsCodeAndMessageInRequestedLanguage(Locale locale) {
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage());

        ResponseEntity<ErrorResponse> response =
                handler.handleBase(new NotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, NUMBER), request);

        assertError(response, ErrorCode.ACCOUNT_NOT_FOUND);
        assertThat(response.getBody().message()).isEqualTo(
                messageSource.getMessage(ErrorCode.ACCOUNT_NOT_FOUND.getMessageKey(), new Object[]{NUMBER}, locale));
        assertThat(response.getBody().path()).isEqualTo(PATH);
        assertThat(response.getBody().timestamp()).isNotNull();
    }

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void handleOther_unexpectedError_returnsInternalErrorInRequestedLanguage(Locale locale) {
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage());

        ResponseEntity<ErrorResponse> response = handler.handleOther(new IllegalStateException(DETAIL), request);

        assertError(response, ErrorCode.INTERNAL_ERROR);
        assertThat(response.getBody().message())
                .isEqualTo(messageSource.getMessage(ErrorCode.INTERNAL_ERROR.getMessageKey(), null, locale))
                .doesNotContain(DETAIL);
    }

    @Test
    void handleValidation_fieldError_returnsErrorsMap() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), OBJECT_NAME);
        bindingResult.addError(new FieldError(OBJECT_NAME, FIELD, FIELD_MESSAGE));
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        when(ex.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handleValidation(ex, request);

        assertError(response, ErrorCode.VALIDATION_ERROR);
        assertThat(response.getBody().errors()).containsEntry(FIELD, FIELD_MESSAGE);
    }

    @Test
    void handleMethodValidation_parameterError_returnsErrorsMap() {
        MethodParameter parameter = mock(MethodParameter.class);
        when(parameter.getParameterName()).thenReturn(PARAM);
        MessageSourceResolvable error = mock(MessageSourceResolvable.class);
        when(error.getDefaultMessage()).thenReturn(FIELD_MESSAGE);
        ParameterValidationResult result = mock(ParameterValidationResult.class);
        when(result.getMethodParameter()).thenReturn(parameter);
        when(result.getResolvableErrors()).thenReturn(List.of(error));
        HandlerMethodValidationException ex = mock(HandlerMethodValidationException.class);
        when(ex.getParameterValidationResults()).thenReturn(List.of(result));

        ResponseEntity<ErrorResponse> response = handler.handleMethodValidation(ex, request);

        assertError(response, ErrorCode.VALIDATION_ERROR);
        assertThat(response.getBody().errors()).containsEntry(PARAM, FIELD_MESSAGE);
    }

    @Test
    void handleMethodValidation_bodyFieldError_returnsFieldNameInErrorsMap() {
        ParameterErrors result = mock(ParameterErrors.class);
        when(result.getFieldErrors()).thenReturn(List.of(new FieldError(OBJECT_NAME, FIELD, FIELD_MESSAGE)));
        HandlerMethodValidationException ex = mock(HandlerMethodValidationException.class);
        when(ex.getParameterValidationResults()).thenReturn(List.of(result));

        ResponseEntity<ErrorResponse> response = handler.handleMethodValidation(ex, request);

        assertError(response, ErrorCode.VALIDATION_ERROR);
        assertThat(response.getBody().errors()).containsEntry(FIELD, FIELD_MESSAGE);
    }

    @Test
    void handleBase_requestIdInMdc_returnsSameRequestId() {
        MDC.put(RequestIdFilter.REQUEST_ID, REQUEST_ID);

        try {
            ResponseEntity<ErrorResponse> response =
                    handler.handleBase(new NotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, NUMBER), request);

            assertThat(response.getBody().requestId()).isEqualTo(REQUEST_ID);
        } finally {
            MDC.remove(RequestIdFilter.REQUEST_ID);
        }
    }

    @Test
    void handleUnsupportedMediaType_formPost_returnsUnsupportedMediaType() {
        ResponseEntity<ErrorResponse> response =
                handler.handleUnsupportedMediaType(new HttpMediaTypeNotSupportedException(DETAIL), request);

        assertError(response, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void handleBase_clientError_warnLineHasCodeAndPathButNoArgsOrStackTrace() {
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            handler.handleBase(new ConflictException(ErrorCode.USER_EMAIL_EXISTS, EMAIL), request);
        } finally {
            logger.detachAppender(appender);
        }

        ILoggingEvent warn = appender.list.get(0);
        assertThat(warn.getLevel()).isEqualTo(Level.WARN);
        assertThat(warn.getFormattedMessage()).contains(ErrorCode.USER_EMAIL_EXISTS.getCode(), PATH).doesNotContain(EMAIL);
        assertThat(warn.getThrowableProxy()).isNull();
    }

    @Test
    void handleNotReadable_badJson_returnsMalformedRequest() {
        ResponseEntity<ErrorResponse> response =
                handler.handleNotReadable(mock(HttpMessageNotReadableException.class), request);

        assertError(response, ErrorCode.MALFORMED_REQUEST);
        assertThat(response.getBody().errors()).isNull();
    }

    @Test
    void handleTypeMismatch_badValue_returnsTypeMismatchWithNameAndValue() {
        MethodArgumentTypeMismatchException ex = mock(MethodArgumentTypeMismatchException.class);
        when(ex.getName()).thenReturn(PARAM);
        when(ex.getValue()).thenReturn(BAD_VALUE);

        ResponseEntity<ErrorResponse> response = handler.handleTypeMismatch(ex, request);

        assertError(response, ErrorCode.TYPE_MISMATCH);
        assertThat(response.getBody().message()).contains(PARAM, BAD_VALUE);
    }

    @Test
    void handleMissingParam_missingParam_returnsMissingParameter() {
        ResponseEntity<ErrorResponse> response = handler.handleMissingParam(
                new MissingServletRequestParameterException(PARAM, "int"), request);

        assertError(response, ErrorCode.MISSING_PARAMETER);
        assertThat(response.getBody().message()).contains(PARAM);
    }

    @Test
    void handleMethodNotSupported_wrongMethod_returnsMethodNotSupported() {
        ResponseEntity<ErrorResponse> response = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException(HttpMethod.PATCH.name()), request);

        assertError(response, ErrorCode.METHOD_NOT_SUPPORTED);
    }

    @Test
    void handleNoResource_unknownUrl_returnsUrlNotFound() {
        ResponseEntity<ErrorResponse> response =
                handler.handleNoResource(mock(NoResourceFoundException.class), request);

        assertError(response, ErrorCode.URL_NOT_FOUND);
        assertThat(response.getBody().message()).contains(PATH);
    }

    @Test
    void handleIntegrity_constraintViolated_returnsDataIntegrityViolation() {
        ResponseEntity<ErrorResponse> response =
                handler.handleIntegrity(new DataIntegrityViolationException(DETAIL), request);

        assertError(response, ErrorCode.DATA_INTEGRITY_VIOLATION);
    }

    @Test
    void handleOptimisticLock_staleVersion_returnsConcurrentUpdate() {
        ResponseEntity<ErrorResponse> response = handler.handleOptimisticLock(
                new ObjectOptimisticLockingFailureException(Account.class, 1L), request);

        assertError(response, ErrorCode.CONCURRENT_UPDATE);
    }

    @Test
    void handleAccessDenied_preAuthorizeFailure_returnsAccessDenied() {
        ResponseEntity<ErrorResponse> response = handler.handleAccessDenied(new AccessDeniedException(DETAIL), request);

        assertError(response, ErrorCode.ACCESS_DENIED);
    }

    private void assertError(ResponseEntity<ErrorResponse> response, ErrorCode errorCode) {
        assertThat(response.getStatusCode()).isEqualTo(errorCode.getStatus());
        assertThat(response.getBody().status()).isEqualTo(errorCode.getStatus().value());
        assertThat(response.getBody().code()).isEqualTo(errorCode.getCode());
    }

    private static ResourceBundleMessageSource messageSource() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }
}
