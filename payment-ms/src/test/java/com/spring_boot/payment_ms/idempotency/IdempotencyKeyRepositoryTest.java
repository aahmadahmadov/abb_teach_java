package com.spring_boot.payment_ms.idempotency;

import com.spring_boot.payment_ms.TestcontainersConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class IdempotencyKeyRepositoryTest {

    private static final String KEY = "repository-key-0001";
    private static final String OTHER_KEY = "repository-key-0002";

    @Autowired
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Test
    void findByUserIdAndIdempotencyKey_savedKey_returnsIt() {
        idempotencyKeyRepository.saveAndFlush(key(KEY, LocalDateTime.now().plusHours(1)));

        IdempotencyKey found = idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY).orElseThrow();

        assertThat(found.getStatus()).isEqualTo(IdempotencyStatus.IN_PROGRESS);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID + 1, KEY)).isEmpty();
    }

    @Test
    void saveAndFlush_sameUserAndKey_violatesUniqueConstraint() {
        idempotencyKeyRepository.saveAndFlush(key(KEY, LocalDateTime.now().plusHours(1)));

        assertThatThrownBy(() -> idempotencyKeyRepository.saveAndFlush(key(KEY, LocalDateTime.now().plusHours(1))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deleteByExpiresAtBefore_oneExpired_deletesOnlyExpired() {
        LocalDateTime now = LocalDateTime.now();
        idempotencyKeyRepository.saveAndFlush(key(KEY, now.minusMinutes(1)));
        idempotencyKeyRepository.saveAndFlush(key(OTHER_KEY, now.plusHours(1)));

        long deleted = idempotencyKeyRepository.deleteByExpiresAtBefore(now);

        assertThat(deleted).isEqualTo(1);
        assertThat(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).isEmpty();
        assertThat(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, OTHER_KEY)).isPresent();
    }

    private IdempotencyKey key(String idempotencyKey, LocalDateTime expiresAt) {
        IdempotencyKey key = new IdempotencyKey();
        key.setUserId(USER_ID);
        key.setIdempotencyKey(idempotencyKey);
        key.setRequestPath("POST /api/payments");
        key.setRequestHash("a".repeat(64));
        key.setStatus(IdempotencyStatus.IN_PROGRESS);
        key.setExpiresAt(expiresAt);
        return key;
    }
}
