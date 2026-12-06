package com.spring_boot.payment_ms.idempotency;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyCleanupJob {

    private final IdempotencyKeyRepository idempotencyKeyRepository;

    @Scheduled(fixedDelayString = "${idempotency.cleanup.fixed-delay}")
    public void deleteExpired() {
        long deleted = idempotencyKeyRepository.deleteByExpiresAtBefore(LocalDateTime.now());
        log.info("Expired idempotency keys deleted: {}", deleted);
    }
}
