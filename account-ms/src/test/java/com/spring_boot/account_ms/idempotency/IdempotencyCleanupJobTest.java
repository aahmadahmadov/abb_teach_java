package com.spring_boot.account_ms.idempotency;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class IdempotencyCleanupJobTest {

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @InjectMocks
    private IdempotencyCleanupJob job;

    @Test
    void deleteExpired_called_deletesKeysExpiredBeforeNow() {
        LocalDateTime before = LocalDateTime.now();

        job.deleteExpired();

        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(idempotencyKeyRepository).deleteByExpiresAtBefore(captor.capture());
        assertThat(captor.getValue()).isBetween(before, LocalDateTime.now());
    }
}
