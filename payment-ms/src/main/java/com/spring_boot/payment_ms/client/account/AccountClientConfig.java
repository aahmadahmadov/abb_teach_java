package com.spring_boot.payment_ms.client.account;

import com.spring_boot.payment_ms.client.common.HeaderRelayInterceptor;
import feign.Logger;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;

public class AccountClientConfig {

    @Bean
    public RequestInterceptor headerRelayInterceptor() {
        return new HeaderRelayInterceptor();
    }

    @Bean
    public ErrorDecoder accountErrorDecoder() {
        return new AccountErrorDecoder();
    }

    @Bean
    public Logger.Level feignLoggerLevel() {
        return Logger.Level.BASIC;
    }
}
