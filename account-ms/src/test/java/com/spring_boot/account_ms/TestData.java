package com.spring_boot.account_ms;

import com.spring_boot.account_ms.config.LanguageLocaleResolver;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.Role;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.stream.Stream;

public final class TestData {

    public static final String ENCODED_PASSWORD = "encoded-password";
    public static final String FIRST_NAME = "Aysel";
    public static final String LAST_NAME = "Məmmədova";
    public static final String OWNER_EMAIL = "owner@bank.az";

    public static final String SECRET = "dGVzdC1zZWNyZXQtZm9yLWF1dG9tYXRlZC10ZXN0cy1vbmx5LTEyMzQ1Njc4OTA=";

    public static final Long ACCOUNT_ID = 1L;
    public static final String LOCALES = "com.spring_boot.account_ms.TestData#locales";

    private static final String ID_FIELD = "id";

    private TestData() {
    }

    public static Stream<Locale> locales() {
        return Stream.of(LanguageLocaleResolver.AZ, LanguageLocaleResolver.EN, LanguageLocaleResolver.RU);
    }

    public static User user(Long id, String email, Role role) {
        User user = new User();
        ReflectionTestUtils.setField(user, ID_FIELD, id);
        user.setFirstName(FIRST_NAME);
        user.setLastName(LAST_NAME);
        user.setEmail(email);
        user.setPassword(ENCODED_PASSWORD);
        user.setRole(role);
        return user;
    }

    public static Account account(String accountNumber, Long ownerId, AccountStatus status, String balance) {
        Account account = new Account();
        ReflectionTestUtils.setField(account, ID_FIELD, ACCOUNT_ID);
        account.setAccountNumber(accountNumber);
        account.setCurrency(Currency.AZN);
        account.setStatus(status);
        account.setBalance(new BigDecimal(balance));
        account.setUser(user(ownerId, OWNER_EMAIL, Role.USER));
        return account;
    }
}
