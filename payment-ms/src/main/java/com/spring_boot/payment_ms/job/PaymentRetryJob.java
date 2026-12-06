package com.spring_boot.payment_ms.job;

import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.exception.BaseException;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import com.spring_boot.payment_ms.service.PaymentService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentRetryJob {

    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final PaymentRetryProperties properties;
    private final PaymentExpiryProperties expiryProperties;

    @PostConstruct
    void checkRetryWindow() {
        if (properties.retryAfter().compareTo(expiryProperties.expireAfter()) >= 0) {
            throw new IllegalStateException("payment.jobs.retry.retry-after (" + properties.retryAfter()
                    + ") must be shorter than payment.jobs.expiry.expire-after (" + expiryProperties.expireAfter() + ")");
        }
    }

    @Scheduled(fixedDelayString = "${payment.jobs.retry.fixed-delay}")
    public void retryPending() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = now.minus(expiryProperties.expireAfter());
        LocalDateTime to = now.minus(properties.retryAfter());
        List<Payment> payments = paymentRepository.findByStatusAndCreatedAtBetweenOrderByIdAsc(PaymentStatus.PENDING, from, to, Limit.of(properties.batchSize()));

        for (Payment payment : payments) {
            MDC.put(RequestIdFilter.REQUEST_ID, UUID.randomUUID().toString());

            try {
                paymentService.retryDebit(payment);
            } catch (BaseException ex) {
                log.info("Payment retry finished: id={}, code={}", payment.getId(), ex.getErrorCode().getCode());
            } catch (RuntimeException ex) {
                log.warn("Payment retry failed: id={}, cause={}", payment.getId(), ex.getClass().getSimpleName());
            } finally {
                MDC.remove(RequestIdFilter.REQUEST_ID);
            }
        }
    }
}
