package com.spring_boot.payment_ms.job;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.exception.AccountServiceUnavailableException;
import com.spring_boot.payment_ms.exception.ConflictException;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import com.spring_boot.payment_ms.service.PaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Limit;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentExpiryJobTest {

    private static final Duration EXPIRE_AFTER = Duration.ofMinutes(15);
    private static final int BATCH_SIZE = 50;
    private static final int SMALL_BATCH_SIZE = 2;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentService paymentService;

    @Spy
    private PaymentExpiryProperties properties = new PaymentExpiryProperties(EXPIRE_AFTER, BATCH_SIZE);

    @InjectMocks
    private PaymentExpiryJob job;

    private final Logger logger = (Logger) LoggerFactory.getLogger(PaymentExpiryJob.class);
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
    void expirePending_oldPending_claimsThenReversesExpiring() {
        Payment pending = new Payment();
        Payment expiring = new Payment();
        ArgumentCaptor<LocalDateTime> before = ArgumentCaptor.forClass(LocalDateTime.class);
        when(paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(PaymentStatus.PENDING), before.capture(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of(pending));
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(BATCH_SIZE))).thenReturn(List.of(expiring));

        job.expirePending();

        assertThat(before.getValue()).isBefore(LocalDateTime.now().minus(EXPIRE_AFTER).plusSeconds(1));
        InOrder order = inOrder(paymentService);
        order.verify(paymentService).claimExpiry(pending);
        order.verify(paymentService).expire(expiring);
    }

    @Test
    void expirePending_claimFails_stillReversesExpiring() {
        Payment pending = new Payment();
        Payment expiring = new Payment();
        when(paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(PaymentStatus.PENDING), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of(pending));
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(BATCH_SIZE))).thenReturn(List.of(expiring));
        doThrow(new IllegalStateException(REMOTE_MESSAGE)).when(paymentService).claimExpiry(pending);

        job.expirePending();

        verify(paymentService).expire(expiring);
    }

    @Test
    void expirePending_firstReverseServiceUnavailable_logsInfoAndContinuesWithNext() {
        Payment first = new Payment();
        Payment second = new Payment();
        when(paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(PaymentStatus.PENDING), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of());
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(BATCH_SIZE))).thenReturn(List.of(first, second));
        doThrow(new AccountServiceUnavailableException(REMOTE_MESSAGE)).when(paymentService).expire(first);

        job.expirePending();

        verify(paymentService, never()).claimExpiry(any());
        verify(paymentService).expire(second);
        assertThat(appender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.INFO);
    }

    @Test
    void expirePending_reverseRejectedWithClientError_logsErrorWithReferenceAndCode() {
        Payment expiring = new Payment();
        expiring.setReference(UUID.randomUUID());
        when(paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(PaymentStatus.PENDING), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of());
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(BATCH_SIZE))).thenReturn(List.of(expiring));
        doThrow(new ConflictException(ErrorCode.ACCOUNT_CONFLICT, REMOTE_MESSAGE)).when(paymentService).expire(expiring);

        job.expirePending();

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.ERROR);
        assertThat(appender.list.get(0).getFormattedMessage()).contains(expiring.getReference().toString(), ErrorCode.ACCOUNT_CONFLICT.getCode());
    }

    @Test
    void expirePending_expiredSaveConflict_logsChangedByAnotherProcess() {
        Payment expiring = new Payment();
        when(paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(PaymentStatus.PENDING), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of());
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(BATCH_SIZE))).thenReturn(List.of(expiring));
        doThrow(new ObjectOptimisticLockingFailureException(Payment.class, 1L)).when(paymentService).expire(expiring);

        job.expirePending();

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.INFO);
        assertThat(appender.list.get(0).getFormattedMessage()).contains("already changed by another process");
    }

    @Test
    void expirePending_unexpectedReverseError_logsWarn() {
        Payment expiring = new Payment();
        when(paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(PaymentStatus.PENDING), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of());
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(BATCH_SIZE))).thenReturn(List.of(expiring));
        doThrow(new IllegalStateException(REMOTE_MESSAGE)).when(paymentService).expire(expiring);

        job.expirePending();

        assertThat(appender.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);
    }

    @Test
    void expirePending_eachPayment_getsOwnRequestIdAndMdcIsCleanAfter() {
        Payment pending = new Payment();
        Payment expiring = new Payment();
        List<String> requestIds = new ArrayList<>();
        when(paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(PaymentStatus.PENDING), any(), eq(Limit.of(BATCH_SIZE))))
                .thenReturn(List.of(pending));
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(BATCH_SIZE))).thenReturn(List.of(expiring));
        doAnswer(invocation -> requestIds.add(MDC.get(RequestIdFilter.REQUEST_ID))).when(paymentService).claimExpiry(pending);
        doAnswer(invocation -> requestIds.add(MDC.get(RequestIdFilter.REQUEST_ID))).when(paymentService).expire(expiring);

        job.expirePending();

        assertThat(requestIds).hasSize(2).doesNotContainNull().doesNotHaveDuplicates();
        assertThat(MDC.get(RequestIdFilter.REQUEST_ID)).isNull();
    }

    @Test
    void expirePending_fullExpiringBatch_nextRunStartsAfterLastId() {
        PaymentExpiryJob smallBatchJob = new PaymentExpiryJob(paymentRepository, paymentService, new PaymentExpiryProperties(EXPIRE_AFTER, SMALL_BATCH_SIZE));
        Payment first = paymentWithId(3L);
        Payment second = paymentWithId(7L);
        Payment third = paymentWithId(9L);
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(SMALL_BATCH_SIZE)))
                .thenReturn(List.of(first, second));
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 7L, Limit.of(SMALL_BATCH_SIZE)))
                .thenReturn(List.of(third));

        smallBatchJob.expirePending();
        smallBatchJob.expirePending();

        InOrder order = inOrder(paymentService);
        order.verify(paymentService).expire(first);
        order.verify(paymentService).expire(second);
        order.verify(paymentService).expire(third);
    }

    @Test
    void expirePending_partialExpiringBatch_nextRunStartsFromBeginning() {
        PaymentExpiryJob smallBatchJob = new PaymentExpiryJob(paymentRepository, paymentService, new PaymentExpiryProperties(EXPIRE_AFTER, SMALL_BATCH_SIZE));
        Payment first = paymentWithId(3L);
        Payment second = paymentWithId(7L);
        Payment third = paymentWithId(9L);
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(SMALL_BATCH_SIZE)))
                .thenReturn(List.of(first, second), List.of(first));
        when(paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 7L, Limit.of(SMALL_BATCH_SIZE)))
                .thenReturn(List.of(third));

        smallBatchJob.expirePending();
        smallBatchJob.expirePending();
        smallBatchJob.expirePending();

        verify(paymentRepository, times(2)).findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, Limit.of(SMALL_BATCH_SIZE));
        verify(paymentService, times(2)).expire(first);
        verify(paymentService).expire(third);
    }

    private Payment paymentWithId(Long id) {
        Payment payment = new Payment();
        ReflectionTestUtils.setField(payment, "id", id);
        return payment;
    }
}
