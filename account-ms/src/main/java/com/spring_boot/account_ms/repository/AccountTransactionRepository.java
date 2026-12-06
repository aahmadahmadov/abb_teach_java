package com.spring_boot.account_ms.repository;

import com.spring_boot.account_ms.entity.AccountTransaction;
import com.spring_boot.account_ms.enums.TransactionType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AccountTransactionRepository extends JpaRepository<AccountTransaction, Long> {

    Optional<AccountTransaction> findByReferenceAndType(String reference, TransactionType type);
}
