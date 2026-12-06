package com.spring_boot.account_ms.repository;

import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestcontainersConfig;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.entity.AccountTransaction;
import com.spring_boot.account_ms.enums.TransactionType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfig.class)
class AccountTransactionRepositoryTest {

    private static final String REFERENCE = "repository-reference-0001";
    private static final BigDecimal AMOUNT = new BigDecimal("25.00");

    @Autowired
    private AccountTransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void findByReferenceAndType_savedTransaction_returnsIt() {
        Account account = accountRepository.findByAccountNumber(SeedData.AYSEL_AZN_ACCOUNT).orElseThrow();
        transactionRepository.saveAndFlush(transaction(account, REFERENCE, TransactionType.DEBIT));

        AccountTransaction found = transactionRepository.findByReferenceAndType(REFERENCE, TransactionType.DEBIT).orElseThrow();

        assertThat(found.getAccount().getId()).isEqualTo(account.getId());
        assertThat(found.getType()).isEqualTo(TransactionType.DEBIT);
        assertThat(found.getAmount()).isEqualByComparingTo(AMOUNT);
        assertThat(found.getBalanceAfter()).isEqualByComparingTo(account.getBalance());
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Test
    void findByReferenceAndType_otherType_returnsEmpty() {
        Account account = accountRepository.findByAccountNumber(SeedData.AYSEL_AZN_ACCOUNT).orElseThrow();
        transactionRepository.saveAndFlush(transaction(account, REFERENCE, TransactionType.VOID));

        assertThat(transactionRepository.findByReferenceAndType(REFERENCE, TransactionType.DEBIT)).isEmpty();
    }

    @Test
    void saveAndFlush_sameReferenceOtherType_isAllowed() {
        Account account = accountRepository.findByAccountNumber(SeedData.AYSEL_AZN_ACCOUNT).orElseThrow();
        transactionRepository.saveAndFlush(transaction(account, REFERENCE, TransactionType.DEBIT));

        transactionRepository.saveAndFlush(transaction(account, REFERENCE, TransactionType.REVERSAL));

        assertThat(transactionRepository.findByReferenceAndType(REFERENCE, TransactionType.REVERSAL)).isPresent();
    }

    @Test
    void saveAndFlush_duplicateReferenceAndType_violatesUniqueConstraint() {
        Account account = accountRepository.findByAccountNumber(SeedData.AYSEL_AZN_ACCOUNT).orElseThrow();
        transactionRepository.saveAndFlush(transaction(account, REFERENCE, TransactionType.DEBIT));

        assertThatThrownBy(() -> transactionRepository.saveAndFlush(transaction(account, REFERENCE, TransactionType.DEBIT)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private AccountTransaction transaction(Account account, String reference, TransactionType type) {
        AccountTransaction transaction = new AccountTransaction();
        transaction.setAccount(account);
        transaction.setReference(reference);
        transaction.setType(type);
        transaction.setAmount(AMOUNT);
        transaction.setBalanceAfter(account.getBalance());
        return transaction;
    }
}
