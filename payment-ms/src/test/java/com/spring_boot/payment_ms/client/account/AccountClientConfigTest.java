package com.spring_boot.payment_ms.client.account;

import com.spring_boot.payment_ms.client.common.HeaderRelayInterceptor;
import feign.Logger;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AccountClientConfigTest {

    private final AccountClientConfig config = new AccountClientConfig();

    @Test
    void headerRelayInterceptor_default_returnsHeaderRelayInterceptor() {
        assertThat(config.headerRelayInterceptor()).isInstanceOf(HeaderRelayInterceptor.class);
    }

    @Test
    void accountErrorDecoder_default_returnsAccountErrorDecoder() {
        assertThat(config.accountErrorDecoder()).isInstanceOf(AccountErrorDecoder.class);
    }

    @Test
    void feignLoggerLevel_default_returnsBasic() {
        assertThat(config.feignLoggerLevel()).isEqualTo(Logger.Level.BASIC);
    }
}
