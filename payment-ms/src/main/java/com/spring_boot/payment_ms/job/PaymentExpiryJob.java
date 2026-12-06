package com.spring_boot.payment_ms.job;

import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.exception.BaseException;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import com.spring_boot.payment_ms.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.domain.Limit;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentExpiryJob {

    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final PaymentExpiryProperties properties;

    private long lastExpiringId = 0;

    @Scheduled(fixedDelayString = "${payment.jobs.expiry.fixed-delay}")
    public void expirePending() {
        LocalDateTime before = LocalDateTime.now().minus(properties.expireAfter());
        List<Payment> pending = paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(PaymentStatus.PENDING, before, Limit.of(properties.batchSize()));

        for (Payment payment : pending) {
            MDC.put(RequestIdFilter.REQUEST_ID, UUID.randomUUID().toString());
            try {
                paymentService.claimExpiry(payment);
            } catch (RuntimeException ex) {
                log.warn("Payment expiry claim failed: id={}, cause={}", payment.getId(), ex.getClass().getSimpleName());
            } finally {
                MDC.remove(RequestIdFilter.REQUEST_ID);
            }
        }

        List<Payment> expiring = paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, lastExpiringId, Limit.of(properties.batchSize()));

        for (Payment payment : expiring) {
            MDC.put(RequestIdFilter.REQUEST_ID, UUID.randomUUID().toString());
            try {
                paymentService.expire(payment);
            } catch (BaseException ex) {
                logReverseFailure(payment, ex);
            } catch (ObjectOptimisticLockingFailureException ex) {
                log.info("Payment expiry skipped, already changed by another process: id={}", payment.getId());
            } catch (RuntimeException ex) {
                log.warn("Payment reverse failed, left {}: id={}, cause={}", PaymentStatus.EXPIRING, payment.getId(), ex.getClass().getSimpleName());
            } finally {
                MDC.remove(RequestIdFilter.REQUEST_ID);
            }
        }

        if (expiring.size() < properties.batchSize()) {
            lastExpiringId = 0;
        } else {
            lastExpiringId = expiring.get(expiring.size() - 1).getId();
        }
    }

    private void logReverseFailure(Payment payment, BaseException ex) {
        if (ex.getStatus().is4xxClientError()) {
            log.error("Payment reverse rejected by account-ms, needs manual check, left {}: id={}, reference={}, code={}",
                    PaymentStatus.EXPIRING, payment.getId(), payment.getReference(), ex.getErrorCode().getCode());
        } else {
            log.info("Payment reverse not done, left {}: id={}, code={}", PaymentStatus.EXPIRING, payment.getId(), ex.getErrorCode().getCode());
        }
    }
}
