package com.spring_boot.payment_ms.integration;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.spring_boot.payment_ms.TestcontainersConfig;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.BALANCE;
import static com.spring_boot.payment_ms.TestData.DESCRIPTION;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
abstract class IntegrationTestBase {

    protected static final String PAYMENTS_URL = "/api/payments";
    protected static final String ACCOUNT_URL = "/api/accounts/by-number/" + ACCOUNT_NUMBER;
    protected static final String DEBIT_URL = ACCOUNT_URL + "/debit";

    protected static final WireMockServer ACCOUNT_MS = new WireMockServer(options().dynamicPort());

    static {
        ACCOUNT_MS.start();
    }

    @DynamicPropertySource
    static void accountServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("account-service.url", ACCOUNT_MS::baseUrl);
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected PaymentRepository paymentRepository;

    @Autowired
    protected CircuitBreakerRegistry circuitBreakerRegistry;

    @BeforeEach
    void resetAccountMs() {
        ACCOUNT_MS.resetAll();
        circuitBreakerRegistry.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    protected void stubAccount(AccountStatus status, Currency currency) {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL)).willReturn(okJson(accountJson(status, currency, BALANCE))));
    }

    protected void stubDebitOk() {
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(DEBIT_URL))
                .willReturn(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE.subtract(AMOUNT)))));
    }

    protected void stubAccountError(HttpStatus status, String message) {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL)).willReturn(errorResponse(status, message)));
    }

    protected ResponseDefinitionBuilder errorResponse(HttpStatus status, String message) {
        return aResponse()
                .withStatus(status.value())
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody("{\"status\":" + status.value() + ",\"message\":\"" + message + "\"}");
    }

    protected String paymentJson(Currency currency) {
        return "{\"accountNumber\":\"" + ACCOUNT_NUMBER + "\",\"amount\":" + AMOUNT + ",\"currency\":\"" + currency
                + "\",\"description\":\"" + DESCRIPTION + "\"}";
    }

    protected String accountJson(AccountStatus status, Currency currency, BigDecimal balance) {
        return "{\"id\":" + ACCOUNT_ID + ",\"accountNumber\":\"" + ACCOUNT_NUMBER + "\",\"currency\":\"" + currency
                + "\",\"balance\":" + balance + ",\"status\":\"" + status + "\"}";
    }
}
