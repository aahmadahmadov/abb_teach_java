package com.spring_boot.account_ms.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ValidationMessage {

    REQUIRED(Keys.REQUIRED),
    SIZE_MAX(Keys.SIZE_MAX),
    SIZE_RANGE(Keys.SIZE_RANGE),
    EMAIL(Keys.EMAIL),
    MIN(Keys.MIN),
    DIGITS(Keys.DIGITS),
    ACCOUNT_NUMBER_PATTERN(Keys.ACCOUNT_NUMBER_PATTERN),
    PASSWORD_STRONG(Keys.PASSWORD_STRONG),
    SORT_ALLOWED(Keys.SORT_ALLOWED);

    private final String key;

    public static final class Keys {
        public static final String REQUIRED = "{validation.required}";
        public static final String SIZE_MAX = "{validation.size.max}";
        public static final String SIZE_RANGE = "{validation.size.range}";
        public static final String EMAIL = "{validation.email}";
        public static final String MIN = "{validation.min}";
        public static final String DIGITS = "{validation.digits}";
        public static final String ACCOUNT_NUMBER_PATTERN = "{validation.accountNumber.pattern}";
        public static final String PASSWORD_STRONG = "{validation.password.strong}";
        public static final String SORT_ALLOWED = "{validation.sort.allowed}";

        private Keys() {
        }
    }
}
