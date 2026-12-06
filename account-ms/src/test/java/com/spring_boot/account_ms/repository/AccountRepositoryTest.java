package com.spring_boot.account_ms.repository;

import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestcontainersConfig;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfig.class)
class AccountRepositoryTest {

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void findByAccountNumber_seedAccount_returnsAccountWithOwner() {
        Account account = accountRepository.findByAccountNumber(SeedData.MURAD_AZN_ACCOUNT).orElseThrow();

        assertThat(account.getCurrency()).isEqualTo(Currency.AZN);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("820.50"));
        assertThat(account.getUser().getId()).isEqualTo(3L);
    }

    @Test
    void findByAccountNumber_unknown_returnsEmpty() {
        assertThat(accountRepository.findByAccountNumber(SeedData.UNKNOWN_ACCOUNT)).isEmpty();
    }

    @Test
    void findWithLockByAccountNumber_seedAccount_returnsAccount() {
        Account account = accountRepository.findWithLockByAccountNumber(SeedData.AYSEL_USD_ACCOUNT).orElseThrow();

        assertThat(account.getCurrency()).isEqualTo(Currency.USD);
        assertThat(account.getUser().getId()).isEqualTo(SeedData.AYSEL_ID);
    }

    @Test
    void findWithLockByAccountNumber_unknown_returnsEmpty() {
        assertThat(accountRepository.findWithLockByAccountNumber(SeedData.UNKNOWN_ACCOUNT)).isEmpty();
    }

    @Test
    void existsByAccountNumber_knownAndUnknown_returnsTrueAndFalse() {
        assertThat(accountRepository.existsByAccountNumber(SeedData.AYSEL_AZN_ACCOUNT)).isTrue();
        assertThat(accountRepository.existsByAccountNumber(SeedData.UNKNOWN_ACCOUNT)).isFalse();
    }

    @Test
    void findAllByUserIdOrderByIdAsc_userWithTwoAccounts_returnsThemInIdOrder() {
        List<Account> accounts = accountRepository.findAllByUserIdOrderByIdAsc(SeedData.AYSEL_ID);

        assertThat(accounts).extracting(Account::getAccountNumber)
                .containsExactly(SeedData.AYSEL_AZN_ACCOUNT, SeedData.AYSEL_USD_ACCOUNT);
    }

    @Test
    void saveAndFlush_staleVersion_throwsOptimisticLock() {
        Account stale = accountRepository.findByAccountNumber(SeedData.LEYLA_AZN_ACCOUNT).orElseThrow();
        entityManager.detach(stale);
        Account fresh = accountRepository.findByAccountNumber(SeedData.LEYLA_AZN_ACCOUNT).orElseThrow();
        fresh.setBalance(fresh.getBalance().subtract(BigDecimal.ONE));
        accountRepository.saveAndFlush(fresh);
        stale.setBalance(stale.getBalance().subtract(BigDecimal.TEN));

        assertThatThrownBy(() -> accountRepository.saveAndFlush(stale))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void saveAndFlush_negativeBalance_violatesCheckConstraint() {
        Account account = accountRepository.findByAccountNumber(SeedData.LEYLA_AZN_ACCOUNT).orElseThrow();
        account.setBalance(new BigDecimal("-1.00"));

        assertThatThrownBy(() -> accountRepository.saveAndFlush(account))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
