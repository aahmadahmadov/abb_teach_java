package com.spring_boot.account_ms.feature;

import com.jayway.jsonpath.JsonPath;
import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.request.CreateAccountRequest;
import com.spring_boot.account_ms.dto.request.DebitRequest;
import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.logging.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountFeatureTest extends FeatureTestBase {

    private static final String FLOW_EMAIL = "account.flow@bank.az";
    private static final String ACCOUNT_NUMBER_PATH = "$.accountNumber";
    private static final BigDecimal DEBIT_AMOUNT = new BigDecimal("100.00");

    @Test
    void newUserFlow_registerLoginCreateListGetDebit_worksEndToEnd() throws Exception {
        RegisterRequest register = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, FLOW_EMAIL, SeedData.PASSWORD);
        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(register)))
                .andExpect(status().isCreated());
        String token = login(FLOW_EMAIL);

        String created = mockMvc.perform(post("/api/accounts").header(HttpHeaders.AUTHORIZATION, token)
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

        mockMvc.perform(post(DEBIT_URL, accountNumber).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(new DebitRequest(DEBIT_AMOUNT))))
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
    void debit_ownActiveAccount_returnsNewBalance() throws Exception {
        BigDecimal expected = new BigDecimal("5000.00").subtract(DEBIT_AMOUNT);

        debit("leyla@bank.az", SeedData.LEYLA_AZN_ACCOUNT, DEBIT_AMOUNT)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(expected.doubleValue()));
    }

    @Test
    void debit_amountAboveBalance_returnsInsufficientBalance() throws Exception {
        debit(SeedData.AYSEL_EMAIL, SeedData.AYSEL_USD_ACCOUNT, new BigDecimal("300.00").add(BigDecimal.ONE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INSUFFICIENT_BALANCE.getCode()));
    }

    @Test
    void debit_blockedAccount_returnsAccountNotActive() throws Exception {
        debit("murad@bank.az", "AZ0000000000000004", DEBIT_AMOUNT)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_NOT_ACTIVE.getCode()));
    }

    @Test
    void debit_otherUsersAccount_returnsForbidden() throws Exception {
        debit(SeedData.AYSEL_EMAIL, SeedData.MURAD_AZN_ACCOUNT, DEBIT_AMOUNT)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_ACCESS_DENIED.getCode()));
    }

    @Test
    void debit_tooManyDecimals_returnsValidationError() throws Exception {
        debit(SeedData.AYSEL_EMAIL, SeedData.AYSEL_AZN_ACCOUNT, new BigDecimal("0.001"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.amount").exists());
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
        debit(SeedData.AYSEL_EMAIL, "AZ123", DEBIT_AMOUNT)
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
    void myAccounts_langOnlySeparator_returnsNormalUnauthorizedError() throws Exception {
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

    private ResultActions debit(String email, String accountNumber,
                                BigDecimal amount) throws Exception {
        return mockMvc.perform(post(DEBIT_URL, accountNumber).header(HttpHeaders.AUTHORIZATION, login(email))
                .contentType(MediaType.APPLICATION_JSON).content(json(new DebitRequest(amount))));
    }
}
