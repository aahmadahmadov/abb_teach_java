package com.spring_boot.account_ms.feature;

import com.jayway.jsonpath.JsonPath;
import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.request.CreateAccountRequest;
import com.spring_boot.account_ms.dto.request.DebitRequest;
import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.entity.AccountTransaction;
import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.TransactionType;
import com.spring_boot.account_ms.idempotency.IdempotencyAspect;
import com.spring_boot.account_ms.logging.RequestIdFilter;
import com.spring_boot.account_ms.repository.AccountRepository;
import com.spring_boot.account_ms.repository.AccountTransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountFeatureTest extends FeatureTestBase {

    private static final String FLOW_EMAIL = "account.flow@bank.az";
    private static final String ACCOUNT_NUMBER_PATH = "$.accountNumber";
    private static final BigDecimal DEBIT_AMOUNT = new BigDecimal("100.00");

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AccountTransactionRepository transactionRepository;

    @Test
    void newUserFlow_registerLoginCreateListGetDebit_worksEndToEnd() throws Exception {
        RegisterRequest register = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, FLOW_EMAIL, SeedData.PASSWORD);
        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(register)))
                .andExpect(status().isCreated());
        String token = login(FLOW_EMAIL);

        String created = mockMvc.perform(post("/api/accounts").header(HttpHeaders.AUTHORIZATION, token).header(IdempotencyAspect.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(json(new CreateAccountRequest(Currency.USD))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value(Currency.USD.name()))
                .andExpect(jsonPath("$.status").value(AccountStatus.ACTIVE.name()))
                .andExpect(jsonPath("$.balance").value(BigDecimal.ZERO.doubleValue()))
                .andReturn().getResponse().getContentAsString();
        String accountNumber = JsonPath.read(created, ACCOUNT_NUMBER_PATH);

        mockMvc.perform(get(MY_ACCOUNTS_URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].accountNumber").value(accountNumber));

        mockMvc.perform(get(BY_NUMBER_URL, accountNumber).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath(ACCOUNT_NUMBER_PATH).value(accountNumber));

        debit(accountNumber, DEBIT_AMOUNT, "feature-flow-debit")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INSUFFICIENT_BALANCE.getCode()));
    }

    @Test
    void getByNumber_ownAccount_returnsOk() throws Exception {
        mockMvc.perform(get(BY_NUMBER_URL, SeedData.AYSEL_AZN_ACCOUNT)
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.AYSEL_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(ACCOUNT_NUMBER_PATH).value(SeedData.AYSEL_AZN_ACCOUNT));
    }

    @Test
    void getByNumber_otherUsersAccount_returnsForbidden() throws Exception {
        mockMvc.perform(get(BY_NUMBER_URL, SeedData.MURAD_AZN_ACCOUNT)
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.AYSEL_EMAIL)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_ACCESS_DENIED.getCode()));
    }

    @Test
    void getByNumber_adminAndOtherUsersAccount_returnsOk() throws Exception {
        mockMvc.perform(get(BY_NUMBER_URL, SeedData.MURAD_AZN_ACCOUNT)
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(ACCOUNT_NUMBER_PATH).value(SeedData.MURAD_AZN_ACCOUNT));
    }

    @Test
    void getByNumber_unknownAccount_returnsNotFound() throws Exception {
        mockMvc.perform(get(BY_NUMBER_URL, SeedData.UNKNOWN_ACCOUNT)
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.ADMIN_EMAIL)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_FOUND.getCode()));
    }

    @Test
    void debit_userToken_returnsForbidden() throws Exception {
        debitAs(login(SeedData.AYSEL_EMAIL), SeedData.AYSEL_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-user-token")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        assertThat(transactionRepository.findByReferenceAndType("feature-user-token", TransactionType.DEBIT)).isEmpty();
    }

    @Test
    void debit_adminToken_returnsForbidden() throws Exception {
        debitAs(login(SeedData.ADMIN_EMAIL), SeedData.ADMIN_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-admin-token")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        assertThat(transactionRepository.findByReferenceAndType("feature-admin-token", TransactionType.DEBIT)).isEmpty();
    }

    @Test
    void debit_serviceToken_returnsNewBalanceAndWritesLedger() throws Exception {
        Account before = accountRepository.findByAccountNumber(SeedData.LEYLA_AZN_ACCOUNT).orElseThrow();
        BigDecimal expected = before.getBalance().subtract(DEBIT_AMOUNT);

        debit(SeedData.LEYLA_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-debit-ok")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(expected.doubleValue()))
                .andExpect(jsonPath("$.userId").value(before.getUser().getId()));

        AccountTransaction transaction = transactionRepository.findByReferenceAndType("feature-debit-ok", TransactionType.DEBIT).orElseThrow();
        assertThat(transaction.getAccount().getId()).isEqualTo(before.getId());
        assertThat(transaction.getType()).isEqualTo(TransactionType.DEBIT);
        assertThat(transaction.getAmount()).isEqualByComparingTo(DEBIT_AMOUNT);
        assertThat(transaction.getBalanceAfter()).isEqualByComparingTo(expected);
    }

    @Test
    void debit_sameReferenceTwice_debitsOnceAndReturnsSameBalance() throws Exception {
        BigDecimal expected = balance(SeedData.TURAL_EUR_ACCOUNT).subtract(DEBIT_AMOUNT);
        long ledgerRows = transactionRepository.count();

        debit(SeedData.TURAL_EUR_ACCOUNT, DEBIT_AMOUNT, "feature-debit-replay")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(expected.doubleValue()));
        debit(SeedData.TURAL_EUR_ACCOUNT, DEBIT_AMOUNT, "feature-debit-replay")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(expected.doubleValue()));

        assertThat(balance(SeedData.TURAL_EUR_ACCOUNT)).isEqualByComparingTo(expected);
        assertThat(transactionRepository.count()).isEqualTo(ledgerRows + 1);
    }

    @Test
    void debit_sameReferenceOtherAmount_returnsReferenceConflict() throws Exception {
        debit(SeedData.ADMIN_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-debit-conflict")
                .andExpect(status().isOk());
        BigDecimal afterFirst = balance(SeedData.ADMIN_AZN_ACCOUNT);

        debit(SeedData.ADMIN_AZN_ACCOUNT, DEBIT_AMOUNT.add(BigDecimal.ONE), "feature-debit-conflict")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.DEBIT_REFERENCE_CONFLICT.getCode()));

        assertThat(balance(SeedData.ADMIN_AZN_ACCOUNT)).isEqualByComparingTo(afterFirst);
    }

    @Test
    void debit_missingReference_returnsValidationError() throws Exception {
        debit(SeedData.AYSEL_AZN_ACCOUNT, DEBIT_AMOUNT, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.reference").exists());
    }

    @Test
    void debit_unknownAccount_returnsNotFound() throws Exception {
        debit(SeedData.UNKNOWN_ACCOUNT, DEBIT_AMOUNT, "feature-debit-unknown")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_FOUND.getCode()));
    }

    @Test
    void debit_amountAboveBalance_returnsInsufficientBalance() throws Exception {
        debit(SeedData.AYSEL_USD_ACCOUNT, balance(SeedData.AYSEL_USD_ACCOUNT).add(BigDecimal.ONE), "feature-debit-insufficient")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INSUFFICIENT_BALANCE.getCode()));
    }

    @Test
    void debit_blockedAccount_returnsAccountNotActive() throws Exception {
        debit(SeedData.MURAD_BLOCKED_ACCOUNT, DEBIT_AMOUNT, "feature-debit-blocked")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_ACTIVE.getCode()));
    }

    @Test
    void debit_tooManyDecimals_returnsValidationError() throws Exception {
        debit(SeedData.AYSEL_AZN_ACCOUNT, new BigDecimal("0.001"), "feature-debit-decimals")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.amount").exists());
    }

    @Test
    void reverse_afterDebit_restoresBalanceAndWritesReversal() throws Exception {
        BigDecimal before = balance(SeedData.MURAD_AZN_ACCOUNT);

        debit(SeedData.MURAD_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-reverse-ok")
                .andExpect(status().isOk());
        reverse(SeedData.MURAD_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-reverse-ok")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(before.doubleValue()));

        assertThat(balance(SeedData.MURAD_AZN_ACCOUNT)).isEqualByComparingTo(before);
        AccountTransaction reversal = transactionRepository.findByReferenceAndType("feature-reverse-ok", TransactionType.REVERSAL).orElseThrow();
        assertThat(reversal.getAmount()).isEqualByComparingTo(DEBIT_AMOUNT);
        assertThat(reversal.getBalanceAfter()).isEqualByComparingTo(before);
    }

    @Test
    void debit_sameReferenceAfterReverse_returnsReferenceClosed() throws Exception {
        BigDecimal before = balance(SeedData.MURAD_AZN_ACCOUNT);

        debit(SeedData.MURAD_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-debit-after-reverse")
                .andExpect(status().isOk());
        reverse(SeedData.MURAD_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-debit-after-reverse")
                .andExpect(status().isOk());
        debit(SeedData.MURAD_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-debit-after-reverse")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.DEBIT_REFERENCE_CLOSED.getCode()));

        assertThat(balance(SeedData.MURAD_AZN_ACCOUNT)).isEqualByComparingTo(before);
    }

    @Test
    void reverse_withoutDebit_voidsReferenceAndLateDebitReturnsReferenceClosed() throws Exception {
        BigDecimal before = balance(SeedData.AYSEL_USD_ACCOUNT);

        reverse(SeedData.AYSEL_USD_ACCOUNT, DEBIT_AMOUNT, "feature-reverse-void")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(before.doubleValue()));
        debit(SeedData.AYSEL_USD_ACCOUNT, DEBIT_AMOUNT, "feature-reverse-void")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.DEBIT_REFERENCE_CLOSED.getCode()));

        assertThat(balance(SeedData.AYSEL_USD_ACCOUNT)).isEqualByComparingTo(before);
        assertThat(transactionRepository.findByReferenceAndType("feature-reverse-void", TransactionType.VOID)).isPresent();
        assertThat(transactionRepository.findByReferenceAndType("feature-reverse-void", TransactionType.DEBIT)).isEmpty();
    }

    @Test
    void reverse_twice_writesOneReversal() throws Exception {
        BigDecimal before = balance(SeedData.AYSEL_AZN_ACCOUNT);
        long ledgerRows = transactionRepository.count();

        debit(SeedData.AYSEL_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-reverse-twice")
                .andExpect(status().isOk());
        reverse(SeedData.AYSEL_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-reverse-twice")
                .andExpect(status().isOk());
        reverse(SeedData.AYSEL_AZN_ACCOUNT, DEBIT_AMOUNT, "feature-reverse-twice")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(before.doubleValue()));

        assertThat(balance(SeedData.AYSEL_AZN_ACCOUNT)).isEqualByComparingTo(before);
        assertThat(transactionRepository.count()).isEqualTo(ledgerRows + 2);
        assertThat(transactionRepository.findByReferenceAndType("feature-reverse-twice", TransactionType.REVERSAL)).isPresent();
    }

    @Test
    void reverse_userToken_returnsForbidden() throws Exception {
        mockMvc.perform(post(REVERSE_URL, SeedData.AYSEL_AZN_ACCOUNT).header(HttpHeaders.AUTHORIZATION, login(SeedData.AYSEL_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON).content(json(new DebitRequest(DEBIT_AMOUNT, "feature-reverse-user"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        assertThat(transactionRepository.findByReferenceAndType("feature-reverse-user", TransactionType.REVERSAL)).isEmpty();
    }

    @Test
    void getByNumber_wrongFormat_returnsValidationErrorWithRequestId() throws Exception {
        MockHttpServletResponse response = mockMvc.perform(get(BY_NUMBER_URL, "abc")
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.AYSEL_EMAIL)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.accountNumber").exists())
                .andReturn().getResponse();

        String requestId = JsonPath.read(response.getContentAsString(), "$.requestId");
        assertThat(requestId).isNotBlank().isEqualTo(response.getHeader(RequestIdFilter.REQUEST_ID_HEADER));
    }

    @Test
    void debit_wrongAccountNumberFormat_returnsValidationError() throws Exception {
        debit("AZ123", DEBIT_AMOUNT, "feature-debit-format")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.accountNumber").exists());
    }

    @Test
    void myAccounts_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get(MY_ACCOUNTS_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void myAccounts_langOnlySeparator_returnsUnauthorized() throws Exception {
        mockMvc.perform(get(MY_ACCOUNTS_URL).param("lang", "-"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void myAccounts_invalidToken_returnsTokenInvalid() throws Exception {
        mockMvc.perform(get(MY_ACCOUNTS_URL).header(HttpHeaders.AUTHORIZATION, bearer("not-a-token")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOKEN_INVALID.getCode()));
    }

    private ResultActions debit(String accountNumber, BigDecimal amount, String reference) throws Exception {
        return debitAs(serviceToken(), accountNumber, amount, reference);
    }

    private ResultActions debitAs(String token, String accountNumber, BigDecimal amount, String reference) throws Exception {
        return mockMvc.perform(post(DEBIT_URL, accountNumber).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(json(new DebitRequest(amount, reference))));
    }

    private ResultActions reverse(String accountNumber, BigDecimal amount, String reference) throws Exception {
        return mockMvc.perform(post(REVERSE_URL, accountNumber).header(HttpHeaders.AUTHORIZATION, serviceToken())
                .contentType(MediaType.APPLICATION_JSON).content(json(new DebitRequest(amount, reference))));
    }

    private BigDecimal balance(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber).orElseThrow().getBalance();
    }
}
