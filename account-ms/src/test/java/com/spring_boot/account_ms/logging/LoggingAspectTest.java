package com.spring_boot.account_ms.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spring_boot.account_ms.controller.AuthController;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.exception.ConflictException;
import com.spring_boot.account_ms.service.AccountService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoggingAspectTest {

    private static final String EMAIL = "aysel@bank.az";
    private static final String PASSWORD = "Test1234";
    private static final String TOKEN = "Bearer test-token";
    private static final String RESULT = "result";

    private final LoggingAspect aspect = new LoggingAspect();
    private final Logger logger = (Logger) LoggerFactory.getLogger(LoggingAspect.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attachAppender() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
        logger.setLevel(null);
    }

    @Test
    void logAround_controllerAtInfo_logsMethodNameWithoutArgs() throws Throwable {
        logger.setLevel(Level.INFO);
        ProceedingJoinPoint pjp = joinPoint(AuthController.class);
        when(pjp.proceed()).thenReturn(RESULT);

        Object result = aspect.logAround(pjp);

        assertThat(result).isEqualTo(RESULT);
        assertThat(appender.list).extracting(ILoggingEvent::getLevel).containsOnly(Level.INFO);
        assertThat(appender.list.get(0).getFormattedMessage()).isEqualTo("--> AuthController.login");
        assertThat(messages()).noneMatch(message -> message.contains(EMAIL) || message.contains(PASSWORD));
    }

    @Test
    void logAround_debugEnabled_logsArgsWithMaskedPasswordAndAuthorization() throws Throwable {
        logger.setLevel(Level.DEBUG);
        ProceedingJoinPoint pjp = joinPoint(AuthController.class);

        aspect.logAround(pjp);

        String entry = appender.list.get(0).getFormattedMessage();
        assertThat(entry).contains(EMAIL, LoggingAspect.MASK).doesNotContain(PASSWORD, TOKEN);
    }

    @Test
    void logAround_serviceAtInfo_logsNothing() throws Throwable {
        logger.setLevel(Level.INFO);

        aspect.logAround(joinPoint(AccountService.class));

        assertThat(appender.list).isEmpty();
    }

    @Test
    void logAround_methodThrows_logsExceptionAndRethrows() throws Throwable {
        logger.setLevel(Level.INFO);
        ProceedingJoinPoint pjp = joinPoint(AuthController.class);
        when(pjp.proceed()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> aspect.logAround(pjp)).isInstanceOf(IllegalStateException.class);

        assertThat(messages().get(1)).startsWith("<x- AuthController.login").endsWith("IllegalStateException").doesNotContain("boom");
    }

    @Test
    void logAround_baseExceptionThrown_logsClassAndErrorCodeWithoutArgs() throws Throwable {
        logger.setLevel(Level.INFO);
        ProceedingJoinPoint pjp = joinPoint(AuthController.class);
        when(pjp.proceed()).thenThrow(new ConflictException(ErrorCode.USER_EMAIL_EXISTS, EMAIL));

        assertThatThrownBy(() -> aspect.logAround(pjp)).isInstanceOf(ConflictException.class);

        assertThat(messages().get(1)).endsWith("ConflictException " + ErrorCode.USER_EMAIL_EXISTS.getCode()).doesNotContain(EMAIL);
    }

    private ProceedingJoinPoint joinPoint(Class<?> type) {
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getDeclaringType()).thenReturn(type);
        when(signature.getDeclaringTypeName()).thenReturn(type.getName());
        when(signature.getName()).thenReturn("login");
        when(signature.getParameterNames()).thenReturn(new String[]{"email", "password", "authorization"});

        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getSignature()).thenReturn(signature);
        when(pjp.getArgs()).thenReturn(new Object[]{EMAIL, PASSWORD, TOKEN});
        return pjp;
    }

    private List<String> messages() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }
}
