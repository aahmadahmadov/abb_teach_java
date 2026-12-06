package com.spring_boot.payment_ms.integration;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.spring_boot.payment_ms.TestcontainersConfig;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.enums.Role;
import com.spring_boot.payment_ms.idempotency.IdempotencyAspect;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import com.spring_boot.payment_ms.security.jwt.JwtAuthUserConverter;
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
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.ADMIN_ID;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.BALANCE;
import static com.spring_boot.payment_ms.TestData.DESCRIPTION;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
abstract class IntegrationTestBase {

    protected static final String PAYMENTS_URL = "/api/payments";
    protected static final String ACCOUNT_URL = "/api/accounts/by-number/" + ACCOUNT_NUMBER;
    protected static final String DEBIT_URL = ACCOUNT_URL + "/debit";
    protected static final String REVERSE_URL = ACCOUNT_URL + "/reverse";
    protected static final String TOKEN_SUBJECT = "user@bank.az";
    protected static final Duration TOKEN_TTL = Duration.ofMinutes(5);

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

    @Autowired
    protected SecretKey jwtSecretKey;

    @Autowired
    protected JwtDecoder jwtDecoder;

    @BeforeEach
    void resetAccountMs() {
        ACCOUNT_MS.resetAll();
        circuitBreakerRegistry.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    protected String userToken(Long userId) {
        return token(Role.USER.name(), userId);
    }

    protected String adminToken() {
        return token(Role.ADMIN.name(), ADMIN_ID);
    }

    protected String serviceToken() {
        return token(Role.SERVICE.name(), null);
    }

    protected String token(String role, Long userId) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .subject(TOKEN_SUBJECT)
                .claim(JwtAuthUserConverter.CLAIM_ROLE, role)
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_TTL));

        if (userId != null) {
            claims.claim(JwtAuthUserConverter.CLAIM_USER_ID, userId);
        }

        String token = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();

        return OAuth2AccessToken.TokenType.BEARER.getValue() + " " + token;
    }

    protected String newKey() {
        return UUID.randomUUID().toString();
    }

    protected ResultActions postPayment(String token, String idempotencyKey, String body) throws Exception {
        MockHttpServletRequestBuilder request = post(PAYMENTS_URL)
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);

        if (idempotencyKey != null) {
            request.header(IdempotencyAspect.HEADER, idempotencyKey);
        }

        return mockMvc.perform(request);
    }

    protected Long readId(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    protected void stubAccount(AccountStatus status, Currency currency) {
        ACCOUNT_MS.stubFor(get(urlPathEqualTo(ACCOUNT_URL)).willReturn(okJson(accountJson(status, currency, BALANCE))));
    }

    protected void stubDebit(ResponseDefinitionBuilder response) {
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(DEBIT_URL)).willReturn(response));
    }

    protected void stubDebitOk() {
        stubDebit(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE.subtract(AMOUNT))));
    }

    protected void stubReverse(ResponseDefinitionBuilder response) {
        ACCOUNT_MS.stubFor(WireMock.post(urlPathEqualTo(REVERSE_URL)).willReturn(response));
    }

    protected void stubReverseOk() {
        stubReverse(okJson(accountJson(AccountStatus.ACTIVE, Currency.AZN, BALANCE)));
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
        return paymentJson(currency, AMOUNT);
    }

    protected String paymentJson(Currency currency, BigDecimal amount) {
        return "{\"accountNumber\":\"" + ACCOUNT_NUMBER + "\",\"amount\":" + amount + ",\"currency\":\"" + currency
                + "\",\"description\":\"" + DESCRIPTION + "\"}";
    }

    protected String accountJson(AccountStatus status, Currency currency, BigDecimal balance) {
        return "{\"id\":" + ACCOUNT_ID + ",\"accountNumber\":\"" + ACCOUNT_NUMBER + "\",\"currency\":\"" + currency
                + "\",\"balance\":" + balance + ",\"status\":\"" + status + "\",\"userId\":" + USER_ID + "}";
    }

    protected String debitJson(Payment payment) {
        return "{\"amount\":" + payment.getAmount() + ",\"reference\":\"" + payment.getReference() + "\"}";
    }

    protected Payment savePayment(PaymentStatus status, Long userId) {
        Payment payment = new Payment();
        payment.setAccountId(ACCOUNT_ID);
        payment.setAccountNumber(ACCOUNT_NUMBER);
        payment.setAmount(AMOUNT);
        payment.setCurrency(Currency.AZN);
        payment.setDescription(DESCRIPTION);
        payment.setStatus(status);
        payment.setUserId(userId);
        payment.setReference(UUID.randomUUID());
        return paymentRepository.save(payment);
    }

    protected void assertServiceToken(LoggedRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        String prefix = OAuth2AccessToken.TokenType.BEARER.getValue() + " ";
        assertThat(authorization).startsWith(prefix);

        Jwt jwt = jwtDecoder.decode(authorization.substring(prefix.length()));
        assertThat(jwt.getClaimAsString(JwtAuthUserConverter.CLAIM_ROLE)).isEqualTo(Role.SERVICE.name());
        assertThat(jwt.hasClaim(JwtAuthUserConverter.CLAIM_USER_ID)).isFalse();
    }
}
