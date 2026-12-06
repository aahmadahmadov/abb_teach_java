package com.spring_boot.payment_ms;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.stream.Stream;

public final class TestData {

    public static final Long ACCOUNT_ID = 1L;
    public static final String ACCOUNT_NUMBER = "AZ0000000000000001";
    public static final Long PAYMENT_ID = 21L;
    public static final Long UNKNOWN_PAYMENT_ID = 99999L;
    public static final Long USER_ID = 2L;
    public static final Long OTHER_USER_ID = 3L;
    public static final Long ADMIN_ID = 1L;

    public static final BigDecimal AMOUNT = new BigDecimal("25.50");
    public static final BigDecimal BALANCE = new BigDecimal("1500.00");
    public static final String DESCRIPTION = "test-description";

    public static final String TOKEN = "Bearer test-token";
    public static final String SERVICE_TOKEN = "Bearer service-token";
    public static final String REQUEST_ID = "test-req-0001";
    public static final String REMOTE_MESSAGE = "remote-message";

    public static final String LOCALES = "com.spring_boot.payment_ms.TestData#locales";

    private TestData() {
    }

    public static Stream<Locale> locales() {
        return Stream.of(Locale.of("az"), Locale.of("en"), Locale.of("ru"));
    }
}
