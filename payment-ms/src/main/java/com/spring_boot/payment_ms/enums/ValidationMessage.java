package com.spring_boot.payment_ms.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ValidationMessage {

    REQUIRED(Keys.REQUIRED),
    SIZE_MAX(Keys.SIZE_MAX),
    MIN(Keys.MIN),
    DIGITS(Keys.DIGITS),
    POSITIVE(Keys.POSITIVE),
    ACCOUNT_NUMBER_PATTERN(Keys.ACCOUNT_NUMBER_PATTERN);

    private final String key;

    public static final class Keys {
        public static final String REQUIRED = "{validation.required}";
        public static final String SIZE_MAX = "{validation.size.max}";
        public static final String MIN = "{validation.min}";
        public static final String DIGITS = "{validation.digits}";
        public static final String POSITIVE = "{validation.positive}";
        public static final String ACCOUNT_NUMBER_PATTERN = "{validation.accountNumber.pattern}";

        private Keys() {
        }
    }
}
