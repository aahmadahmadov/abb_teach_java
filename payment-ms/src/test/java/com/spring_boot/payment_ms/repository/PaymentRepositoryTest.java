package com.spring_boot.payment_ms.repository;

import com.spring_boot.payment_ms.TestcontainersConfig;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.OTHER_USER_ID;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PaymentRepositoryTest {

    private static final List<Long> ACCOUNT_PAYMENT_IDS_NEWEST_FIRST = List.of(14L, 8L, 2L, 1L);
    private static final Limit ALL = Limit.of(100);

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void findByAccountNumberOrderByIdDesc_seedAccount_returnsOnlyThisAccountNewestFirst() {
        List<Payment> result = paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, ALL);

        assertThat(result).extracting(Payment::getId).containsExactlyElementsOf(ACCOUNT_PAYMENT_IDS_NEWEST_FIRST);
        assertThat(result).extracting(Payment::getAccountNumber).containsOnly(ACCOUNT_NUMBER);
    }

    @Test
    void findByAccountNumberOrderByIdDesc_limit_returnsFirstRowsOnly() {
        List<Payment> result = paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(2));

        assertThat(result).extracting(Payment::getId).containsExactly(14L, 8L);
    }

    @Test
    void findByAccountNumberAndIdLessThanOrderByIdDesc_cursorId_returnsRowsAfterCursor() {
        List<Payment> result = paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(ACCOUNT_NUMBER, 8L, ALL);

        assertThat(result).extracting(Payment::getId).containsExactly(2L, 1L);
    }

    @Test
    void findByAccountNumberAndIdLessThanOrderByIdDesc_limit_returnsFirstRowsOnly() {
        List<Payment> result = paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(ACCOUNT_NUMBER, 14L, Limit.of(1));

        assertThat(result).extracting(Payment::getId).containsExactly(8L);
    }

    @Test
    void findByAccountNumberOrderByIdDesc_unknownAccount_returnsEmptyList() {
        List<Payment> result = paymentRepository.findByAccountNumberOrderByIdDesc("AZ0000000000009999", ALL);

        assertThat(result).isEmpty();
    }

    @Test
    void findByAccountNumberAndUserIdOrderByIdDesc_owner_returnsOnlyOwnRowsNewestFirst() {
        Payment otherUsers = paymentRepository.saveAndFlush(payment(PaymentStatus.COMPLETED, OTHER_USER_ID));

        List<Payment> result = paymentRepository.findByAccountNumberAndUserIdOrderByIdDesc(ACCOUNT_NUMBER, USER_ID, ALL);

        assertThat(result).extracting(Payment::getId).containsExactlyElementsOf(ACCOUNT_PAYMENT_IDS_NEWEST_FIRST);
        assertThat(result).extracting(Payment::getId).doesNotContain(otherUsers.getId());
    }

    @Test
    void findByAccountNumberAndUserIdOrderByIdDesc_otherUser_returnsOnlyHisRows() {
        Payment otherUsers = paymentRepository.saveAndFlush(payment(PaymentStatus.COMPLETED, OTHER_USER_ID));

        List<Payment> result = paymentRepository.findByAccountNumberAndUserIdOrderByIdDesc(ACCOUNT_NUMBER, OTHER_USER_ID, ALL);

        assertThat(result).extracting(Payment::getId).containsExactly(otherUsers.getId());
    }

    @Test
    void findByAccountNumberAndUserIdAndIdLessThanOrderByIdDesc_ownerAndCursorId_returnsOwnRowsAfterCursor() {
        List<Payment> result = paymentRepository.findByAccountNumberAndUserIdAndIdLessThanOrderByIdDesc(ACCOUNT_NUMBER, USER_ID, 8L, Limit.of(1));

        assertThat(result).extracting(Payment::getId).containsExactly(2L);
    }

    @Test
    void findByStatusAndCreatedAtBeforeOrderByIdAsc_mixedRows_returnsOnlyOldRowsWithStatusOldestIdFirst() {
        Payment oldPending = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        Payment secondOldPending = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        Payment oldFailed = paymentRepository.saveAndFlush(payment(PaymentStatus.FAILED, USER_ID));
        LocalDateTime now = LocalDateTime.now();
        moveCreatedAt(oldPending, now.minusHours(1));
        moveCreatedAt(secondOldPending, now.minusHours(1));
        moveCreatedAt(oldFailed, now.minusHours(1));

        List<Payment> result = paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(PaymentStatus.PENDING, now.minusMinutes(1), ALL);

        assertThat(result).extracting(Payment::getId).containsExactly(oldPending.getId(), secondOldPending.getId());
    }

    @Test
    void findByStatusAndCreatedAtBeforeOrderByIdAsc_limit_returnsFirstRowsOnly() {
        Payment first = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        Payment second = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        moveCreatedAt(first, LocalDateTime.now().minusHours(1));
        moveCreatedAt(second, LocalDateTime.now().minusHours(1));

        List<Payment> result = paymentRepository.findByStatusAndCreatedAtBeforeOrderByIdAsc(PaymentStatus.PENDING, LocalDateTime.now(), Limit.of(1));

        assertThat(result).extracting(Payment::getId).containsExactly(first.getId());
    }

    @Test
    void findByStatusAndCreatedAtBetweenOrderByIdAsc_pendingOfDifferentAge_returnsOnlyRowsInsideWindow() {
        Payment tooOld = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        Payment inWindow = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        Payment secondInWindow = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));
        Payment failedInWindow = paymentRepository.saveAndFlush(payment(PaymentStatus.FAILED, USER_ID));
        LocalDateTime now = LocalDateTime.now();
        moveCreatedAt(tooOld, now.minusHours(1));
        moveCreatedAt(inWindow, now.minusMinutes(5));
        moveCreatedAt(secondInWindow, now.minusMinutes(5));
        moveCreatedAt(failedInWindow, now.minusMinutes(5));

        List<Payment> result = paymentRepository.findByStatusAndCreatedAtBetweenOrderByIdAsc(PaymentStatus.PENDING, now.minusMinutes(15), now.minusMinutes(1), ALL);

        assertThat(result).extracting(Payment::getId).containsExactly(inWindow.getId(), secondInWindow.getId());
    }

    @Test
    void findByStatusAndIdGreaterThanOrderByIdAsc_mixedStatuses_returnsOnlyThatStatusOldestIdFirst() {
        Payment first = paymentRepository.saveAndFlush(payment(PaymentStatus.EXPIRING, USER_ID));
        Payment second = paymentRepository.saveAndFlush(payment(PaymentStatus.EXPIRING, USER_ID));
        paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));

        List<Payment> result = paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, 0L, ALL);

        assertThat(result).extracting(Payment::getId).containsExactly(first.getId(), second.getId());
    }

    @Test
    void findByStatusAndIdGreaterThanOrderByIdAsc_cursorAndLimit_returnsNextRowsAfterCursorOnly() {
        Payment first = paymentRepository.saveAndFlush(payment(PaymentStatus.EXPIRING, USER_ID));
        Payment second = paymentRepository.saveAndFlush(payment(PaymentStatus.EXPIRING, USER_ID));
        paymentRepository.saveAndFlush(payment(PaymentStatus.EXPIRING, USER_ID));

        List<Payment> result = paymentRepository.findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus.EXPIRING, first.getId(), Limit.of(1));

        assertThat(result).extracting(Payment::getId).containsExactly(second.getId());
    }

    @Test
    void save_newPayment_setsIdTimestampAndVersion() {
        Payment saved = paymentRepository.saveAndFlush(payment(PaymentStatus.PENDING, USER_ID));

        assertThat(saved.getId()).isGreaterThan(20L);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getVersion()).isZero();
    }

    private Payment payment(PaymentStatus status, Long userId) {
        Payment payment = new Payment();
        payment.setAccountId(ACCOUNT_ID);
        payment.setAccountNumber(ACCOUNT_NUMBER);
        payment.setAmount(AMOUNT);
        payment.setCurrency(Currency.AZN);
        payment.setStatus(status);
        payment.setUserId(userId);
        payment.setReference(UUID.randomUUID());
        return payment;
    }

    private void moveCreatedAt(Payment payment, LocalDateTime createdAt) {
        entityManager.createNativeQuery("UPDATE payments SET created_at = :createdAt WHERE id = :id")
                .setParameter("createdAt", createdAt)
                .setParameter("id", payment.getId())
                .executeUpdate();
    }
}
