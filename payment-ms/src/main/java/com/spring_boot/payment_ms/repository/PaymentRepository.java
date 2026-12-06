package com.spring_boot.payment_ms.repository;

import com.spring_boot.payment_ms.entity.Payment;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByAccountNumberOrderByIdDesc(String accountNumber, Limit limit);

    List<Payment> findByAccountNumberAndIdLessThanOrderByIdDesc(String accountNumber, Long id, Limit limit);
}
