package com.spring_boot.payment_ms.repository;

import com.spring_boot.payment_ms.TestcontainersConfig;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;

import java.util.List;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfig.class)
class PaymentRepositoryTest {

    private static final List<Long> ACCOUNT_PAYMENT_IDS_NEWEST_FIRST = List.of(14L, 8L, 2L, 1L);
    private static final Limit ALL = Limit.of(100);

    @Autowired
    private PaymentRepository paymentRepository;

    @Test
    void findByAccountNumberOrderByIdDesc_returnsOnlyThisAccountNewestFirst() {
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
    void findByAccountNumberAndIdLessThanOrderByIdDesc_returnsRowsAfterCursor() {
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
    void save_newPayment_setsIdTimestampAndVersion() {
        Payment payment = new Payment();
        payment.setAccountId(ACCOUNT_ID);
        payment.setAccountNumber(ACCOUNT_NUMBER);
        payment.setAmount(AMOUNT);
        payment.setCurrency(Currency.AZN);
        payment.setStatus(PaymentStatus.PENDING);

        Payment saved = paymentRepository.saveAndFlush(payment);

        assertThat(saved.getId()).isGreaterThan(20L);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getVersion()).isZero();
    }
}
