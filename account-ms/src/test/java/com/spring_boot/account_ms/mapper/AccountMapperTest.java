package com.spring_boot.account_ms.mapper;

import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.response.AccountResponse;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.enums.AccountStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AccountMapperTest {

    private static final String NUMBER = "AZ0000000000000001";
    private static final String BALANCE = "10.00";
    private static final Long OWNER_ID = 2L;

    private final AccountMapper accountMapper = new AccountMapperImpl();

    @Test
    void toResponse_account_copiesAllFields() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.BLOCKED, BALANCE);

        AccountResponse result = accountMapper.toResponse(account);

        assertThat(result.id()).isEqualTo(TestData.ACCOUNT_ID);
        assertThat(result.accountNumber()).isEqualTo(NUMBER);
        assertThat(result.currency()).isEqualTo(account.getCurrency());
        assertThat(result.balance()).isEqualByComparingTo(BALANCE);
        assertThat(result.status()).isEqualTo(AccountStatus.BLOCKED);
        assertThat(result.userId()).isEqualTo(OWNER_ID);
    }

    @Test
    void toResponse_null_returnsNull() {
        assertThat(accountMapper.toResponse(null)).isNull();
    }

    @Test
    void toResponseList_accounts_mapsEveryAccount() {
        List<Account> accounts = List.of(TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE));

        List<AccountResponse> result = accountMapper.toResponseList(accounts);

        assertThat(result).hasSize(accounts.size());
        assertThat(result.get(0).accountNumber()).isEqualTo(NUMBER);
    }

    @Test
    void toResponseList_null_returnsNull() {
        assertThat(accountMapper.toResponseList(null)).isNull();
    }
}
