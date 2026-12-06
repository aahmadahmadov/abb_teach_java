package com.spring_boot.payment_ms.repository;

import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByAccountNumberOrderByIdDesc(String accountNumber, Limit limit);

    List<Payment> findByAccountNumberAndIdLessThanOrderByIdDesc(String accountNumber, Long id, Limit limit);

    List<Payment> findByAccountNumberAndUserIdOrderByIdDesc(String accountNumber, Long userId, Limit limit);

    List<Payment> findByAccountNumberAndUserIdAndIdLessThanOrderByIdDesc(String accountNumber, Long userId, Long id, Limit limit);

    List<Payment> findByStatusAndCreatedAtBeforeOrderByIdAsc(PaymentStatus status, LocalDateTime before, Limit limit);

    List<Payment> findByStatusAndCreatedAtBetweenOrderByIdAsc(PaymentStatus status, LocalDateTime from, LocalDateTime to, Limit limit);

    List<Payment> findByStatusAndIdGreaterThanOrderByIdAsc(PaymentStatus status, Long id, Limit limit);
}
