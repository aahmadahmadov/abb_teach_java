package com.spring_boot.payment_ms.job;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import com.spring_boot.payment_ms.service.PaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Limit;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentRetryJobTest {

    private static final Duration RETRY_AFTER = Duration.ofSeconds(30);
    private static final Duration EXPIRE_AFTER = Duration.ofMinutes(15);
    private static final int BATCH_SIZE = 50;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentService paymentService;

    @Spy
    private PaymentRetryProperties properties = new PaymentRetryProperties(RETRY_AFTER, BATCH_SIZE);

    @Spy
    private PaymentExpiryProperties expiryProperties = new PaymentExpiryProperties(EXPIRE_AFTER, BATCH_SIZE);

    @InjectMocks
    private PaymentRetryJob job;

    private final Logger logger = (Logger) LoggerFactory.getLogger(PaymentRetryJob.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attachAppender() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
    }

    @Test
    void retryPending_pendingPayments_retriesEachAndReadsOnlyBetweenExpireAfterAndRetryAfter() {
        Payment first = new Payment();
        Payment second = new Payment();
        ArgumentCaptor<LocalDateTime> from = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> to = ArgumentCaptor.forClass(LocalDateTime.class);
        when(paymentRepository.findByStatusAndCreatedAtBetweenOrderByIdAsc(eq(PaymentStatus.PENDING), from.capture(), to.capture(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of(first, second));

        job.retryPending();

        assertThat(Duration.between(from.getValue(), to.getValue())).isEqualTo(EXPIRE_AFTER.minus(RETRY_AFTER));
        assertThat(to.getValue()).isBefore(LocalDateTime.now().minus(RETRY_AFTER).plusSeconds(1));
        verify(paymentService).retryDebit(first);
        verify(paymentService).retryDebit(second);
    }

    @Test
    void retryPending_firstPaymentRejected_logsInfoAndContinuesWithNext() {
        Payment first = new Payment();
        Payment second = new Payment();
        when(paymentRepository.findByStatusAndCreatedAtBetweenOrderByIdAsc(eq(PaymentStatus.PENDING), any(), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of(first, second));
        doThrow(new BadRequestException(ErrorCode.ACCOUNT_REQUEST_REJECTED, REMOTE_MESSAGE)).when(paymentService).retryDebit(first);

        job.retryPending();

        verify(paymentService).retryDebit(second);
        assertThat(appender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.INFO);
    }

    @Test
    void retryPending_unexpectedError_logsWarnAndContinuesWithNext() {
        Payment first = new Payment();
        Payment second = new Payment();
        when(paymentRepository.findByStatusAndCreatedAtBetweenOrderByIdAsc(eq(PaymentStatus.PENDING), any(), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of(first, second));
        doThrow(new IllegalStateException(REMOTE_MESSAGE)).when(paymentService).retryDebit(first);

        job.retryPending();

        verify(paymentService).retryDebit(second);
        assertThat(appender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
    }

    @Test
    void retryPending_eachPayment_getsOwnRequestIdAndMdcIsCleanAfter() {
        Payment first = new Payment();
        Payment second = new Payment();
        List<String> requestIds = new ArrayList<>();
        when(paymentRepository.findByStatusAndCreatedAtBetweenOrderByIdAsc(eq(PaymentStatus.PENDING), any(), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of(first, second));
        doAnswer(invocation -> requestIds.add(MDC.get(RequestIdFilter.REQUEST_ID))).when(paymentService).retryDebit(any());

        job.retryPending();

        assertThat(requestIds).hasSize(2).doesNotContainNull().doesNotHaveDuplicates();
        assertThat(MDC.get(RequestIdFilter.REQUEST_ID)).isNull();
    }

    @Test
    void retryPending_noPendingPayments_callsNothing() {
        when(paymentRepository.findByStatusAndCreatedAtBetweenOrderByIdAsc(eq(PaymentStatus.PENDING), any(), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of());

        job.retryPending();

        verify(paymentService, never()).retryDebit(any());
    }

    @Test
    void checkRetryWindow_retryAfterShorterThanExpireAfter_passes() {
        assertThatCode(() -> job.checkRetryWindow()).doesNotThrowAnyException();
    }

    @Test
    void checkRetryWindow_retryAfterNotShorterThanExpireAfter_throwsIllegalState() {
        PaymentRetryJob misconfiguredJob = new PaymentRetryJob(paymentRepository, paymentService,
                new PaymentRetryProperties(EXPIRE_AFTER, BATCH_SIZE), new PaymentExpiryProperties(EXPIRE_AFTER, BATCH_SIZE));

        assertThatThrownBy(misconfiguredJob::checkRetryWindow)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("retry-after")
                .hasMessageContaining("expire-after");
    }
}
