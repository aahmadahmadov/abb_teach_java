package com.spring_boot.payment_ms.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spring_boot.payment_ms.client.account.AccountClient;
import com.spring_boot.payment_ms.controller.PaymentController;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.service.PaymentService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoggingAspectTest {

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
        ProceedingJoinPoint pjp = joinPoint(PaymentController.class);
        when(pjp.proceed()).thenReturn(RESULT);

        Object result = aspect.logAround(pjp);

        assertThat(result).isEqualTo(RESULT);
        assertThat(appender.list).extracting(ILoggingEvent::getLevel).containsOnly(Level.INFO);
        assertThat(messages().get(0)).isEqualTo("--> PaymentController.create");
        assertThat(messages()).noneMatch(message -> message.contains(ACCOUNT_NUMBER));
    }

    @Test
    void logAround_clientAtInfo_logsAtInfo() throws Throwable {
        logger.setLevel(Level.INFO);

        aspect.logAround(joinPoint(AccountClient.class));

        assertThat(messages()).hasSize(2).first().isEqualTo("--> AccountClient.create");
    }

    @Test
    void logAround_debugEnabled_logsArgsWithMaskedToken() throws Throwable {
        logger.setLevel(Level.DEBUG);

        aspect.logAround(joinPoint(PaymentController.class));

        assertThat(messages().get(0)).contains(ACCOUNT_NUMBER, LoggingAspect.MASK).doesNotContain(TOKEN);
    }

    @Test
    void logAround_serviceAtInfo_logsNothing() throws Throwable {
        logger.setLevel(Level.INFO);

        aspect.logAround(joinPoint(PaymentService.class));

        assertThat(appender.list).isEmpty();
    }

    @Test
    void logAround_baseExceptionThrown_logsClassAndCodeWithoutMessage() throws Throwable {
        logger.setLevel(Level.INFO);
        ProceedingJoinPoint pjp = joinPoint(PaymentController.class);
        when(pjp.proceed()).thenThrow(new BadRequestException(ErrorCode.ACCOUNT_REQUEST_REJECTED, REMOTE_MESSAGE));

        assertThatThrownBy(() -> aspect.logAround(pjp)).isInstanceOf(BadRequestException.class);

        assertThat(messages().get(1)).startsWith("<x- PaymentController.create")
                .endsWith("BadRequestException " + ErrorCode.ACCOUNT_REQUEST_REJECTED.getCode())
                .doesNotContain(REMOTE_MESSAGE);
    }

    @Test
    void logAround_otherExceptionThrown_logsClassWithoutMessage() throws Throwable {
        logger.setLevel(Level.INFO);
        ProceedingJoinPoint pjp = joinPoint(PaymentController.class);
        when(pjp.proceed()).thenThrow(new IllegalStateException(ACCOUNT_NUMBER));

        assertThatThrownBy(() -> aspect.logAround(pjp)).isInstanceOf(IllegalStateException.class);

        assertThat(messages().get(1)).endsWith("IllegalStateException").doesNotContain(ACCOUNT_NUMBER);
    }

    private ProceedingJoinPoint joinPoint(Class<?> type) {
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getDeclaringType()).thenReturn(type);
        when(signature.getDeclaringTypeName()).thenReturn(type.getName());
        when(signature.getName()).thenReturn("create");
        when(signature.getParameterNames()).thenReturn(new String[]{"accountNumber", "accessToken"});

        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getSignature()).thenReturn(signature);
        when(pjp.getArgs()).thenReturn(new Object[]{ACCOUNT_NUMBER, TOKEN});
        return pjp;
    }

    private List<String> messages() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }
}
