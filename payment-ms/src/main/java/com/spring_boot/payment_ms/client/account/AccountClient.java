package com.spring_boot.payment_ms.client.account;

import com.spring_boot.payment_ms.client.account.dto.AccountResponse;
import com.spring_boot.payment_ms.client.account.dto.DebitRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "account-ms", url = "${account-service.url}", configuration = AccountClientConfig.class, fallbackFactory = AccountClientFallbackFactory.class)
public interface AccountClient {
    @GetMapping("/api/accounts/by-number/{accountNumber}")
    AccountResponse getByAccountNumber(@PathVariable("accountNumber") String accountNumber);

    @PostMapping("/api/accounts/by-number/{accountNumber}/debit")
    AccountResponse debit(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization, @PathVariable("accountNumber") String accountNumber, @RequestBody DebitRequest request);

    @PostMapping("/api/accounts/by-number/{accountNumber}/reverse")
    AccountResponse reverse(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization, @PathVariable("accountNumber") String accountNumber, @RequestBody DebitRequest request);
}
