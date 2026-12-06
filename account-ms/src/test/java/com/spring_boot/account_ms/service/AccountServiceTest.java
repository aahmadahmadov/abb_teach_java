package com.spring_boot.account_ms.service;

import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.request.CreateAccountRequest;
import com.spring_boot.account_ms.dto.request.DebitRequest;
import com.spring_boot.account_ms.dto.response.AccountResponse;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.exception.BadRequestException;
import com.spring_boot.account_ms.exception.ForbiddenException;
import com.spring_boot.account_ms.exception.NotFoundException;
import com.spring_boot.account_ms.mapper.AccountMapper;
import com.spring_boot.account_ms.repository.AccountRepository;
import com.spring_boot.account_ms.repository.UserRepository;
import com.spring_boot.account_ms.security.AuthUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final String NUMBER = "AZ0000000000000001";
    private static final String BALANCE = "10.00";
    private static final String ABOVE_BALANCE = "10.01";
    private static final String SMALL_AMOUNT = "2.50";
    private static final String AZN_SUFFIX = " " + Currency.AZN;
    private static final String BALANCE_AFTER_SMALL_AMOUNT = "7.50";
    private static final Long OWNER_ID = 2L;
    private static final AuthUser OWNER = new AuthUser(OWNER_ID, "aysel@bank.az", Role.USER);
    private static final AuthUser OTHER_USER = new AuthUser(3L, "murad@bank.az", Role.USER);
    private static final AuthUser ADMIN = new AuthUser(1L, "admin@bank.az", Role.ADMIN);

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccountMapper accountMapper;

    @InjectMocks
    private AccountService accountService;

    @Test
    void create_numberTakenOnce_generatesNewNumberAndSavesActiveAccount() {
        User user = TestData.user(OWNER_ID, TestData.OWNER_EMAIL, Role.USER);
        AccountResponse response = response(BigDecimal.ZERO.toPlainString());
        when(userRepository.getReferenceById(OWNER_ID)).thenReturn(user);
        when(accountRepository.existsByAccountNumber(anyString())).thenReturn(true, false);
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(accountMapper.toResponse(any(Account.class))).thenReturn(response);

        AccountResponse result = accountService.create(OWNER_ID, new CreateAccountRequest(Currency.USD));

        assertThat(result).isEqualTo(response);
        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(captor.capture());
        Account saved = captor.getValue();
        assertThat(saved.getAccountNumber()).matches("AZ\\d{16}");
        assertThat(saved.getCurrency()).isEqualTo(Currency.USD);
        assertThat(saved.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(saved.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(saved.getUser()).isSameAs(user);
        verify(accountRepository, times(2)).existsByAccountNumber(anyString());
    }

    @Test
    void getMy_userHasAccounts_returnsMappedList() {
        List<Account> accounts = List.of(TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE));
        List<AccountResponse> responses = List.of(response(BALANCE));
        when(accountRepository.findAllByUserIdOrderByIdAsc(OWNER_ID)).thenReturn(accounts);
        when(accountMapper.toResponseList(accounts)).thenReturn(responses);

        List<AccountResponse> result = accountService.getMy(OWNER_ID);

        assertThat(result).isEqualTo(responses);
    }

    @Test
    void getByAccountNumber_notFound_throwsNotFound() {
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getByAccountNumber(NUMBER, OWNER))
                .isInstanceOf(NotFoundException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);
    }

    @Test
    void getByAccountNumber_ownAccount_returnsAccount() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE);
        AccountResponse response = response(BALANCE);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));
        when(accountMapper.toResponse(account)).thenReturn(response);

        AccountResponse result = accountService.getByAccountNumber(NUMBER, OWNER);

        assertThat(result).isEqualTo(response);
    }

    @Test
    void getByAccountNumber_otherUsersAccount_throwsForbidden() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.getByAccountNumber(NUMBER, OTHER_USER))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_ACCESS_DENIED);
    }

    @Test
    void getByAccountNumber_adminAndOtherUsersAccount_returnsAccount() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE);
        AccountResponse response = response(BALANCE);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));
        when(accountMapper.toResponse(account)).thenReturn(response);

        AccountResponse result = accountService.getByAccountNumber(NUMBER, ADMIN);

        assertThat(result).isEqualTo(response);
    }

    @Test
    void debit_notFound_throwsNotFound() {
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.debit(NUMBER, debit(SMALL_AMOUNT), OWNER))
                .isInstanceOf(NotFoundException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);
    }

    @Test
    void debit_otherUsersAccount_throwsForbidden() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.debit(NUMBER, debit(SMALL_AMOUNT), OTHER_USER))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_ACCESS_DENIED);
        verify(accountRepository, never()).save(any());
    }

    @Test
    void debit_accountNotActive_throwsBadRequest() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.BLOCKED, BALANCE);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.debit(NUMBER, debit(SMALL_AMOUNT), OWNER))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ACCOUNT_NOT_ACTIVE)
                .extracting("args")
                .isEqualTo(new Object[]{NUMBER, AccountStatus.BLOCKED.name()});
        verify(accountRepository, never()).save(any());
    }

    @Test
    void debit_amountAboveBalance_throwsBadRequest() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.debit(NUMBER, debit(ABOVE_BALANCE), OWNER))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INSUFFICIENT_BALANCE)
                .extracting("args")
                .isEqualTo(new Object[]{NUMBER, BALANCE + AZN_SUFFIX, ABOVE_BALANCE + AZN_SUFFIX});
        assertThat(account.getBalance()).isEqualByComparingTo(BALANCE);
        verify(accountRepository, never()).save(any());
    }

    @Test
    void debit_amountBelowBalance_subtractsAndSaves() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE);
        AccountResponse response = response(BALANCE_AFTER_SMALL_AMOUNT);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));
        when(accountRepository.save(account)).thenReturn(account);
        when(accountMapper.toResponse(account)).thenReturn(response);

        AccountResponse result = accountService.debit(NUMBER, debit(SMALL_AMOUNT), OWNER);

        assertThat(result).isEqualTo(response);
        assertThat(account.getBalance()).isEqualByComparingTo(BALANCE_AFTER_SMALL_AMOUNT);
    }

    @Test
    void debit_amountEqualsBalance_leavesZero() {
        Account account = TestData.account(NUMBER, OWNER_ID, AccountStatus.ACTIVE, BALANCE);
        when(accountRepository.findByAccountNumber(NUMBER)).thenReturn(Optional.of(account));
        when(accountRepository.save(account)).thenReturn(account);
        when(accountMapper.toResponse(account)).thenReturn(response(BigDecimal.ZERO.toPlainString()));

        accountService.debit(NUMBER, debit(BALANCE), ADMIN);

        assertThat(account.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(accountRepository).save(account);
    }

    private DebitRequest debit(String amount) {
        return new DebitRequest(new BigDecimal(amount));
    }

    private AccountResponse response(String balance) {
        return new AccountResponse(TestData.ACCOUNT_ID, NUMBER, Currency.AZN, new BigDecimal(balance), AccountStatus.ACTIVE);
    }
}
