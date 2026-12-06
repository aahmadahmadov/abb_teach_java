package com.spring_boot.account_ms.feature;

import com.jayway.jsonpath.JsonPath;
import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.request.CreateAccountRequest;
import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.idempotency.IdempotencyAspect;
import com.spring_boot.account_ms.idempotency.IdempotencyKey;
import com.spring_boot.account_ms.idempotency.IdempotencyKeyRepository;
import com.spring_boot.account_ms.idempotency.IdempotencyStatus;
import com.spring_boot.account_ms.repository.AccountRepository;
import com.spring_boot.account_ms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountIdempotencyFeatureTest extends FeatureTestBase {

    private static final String ACCOUNTS_URL = "/api/accounts";
    private static final String ID_PATH = "$.id";
    private static final String CODE_PATH = "$.code";

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Test
    void create_withoutKey_returnsKeyMissing() throws Exception {
        String email = "idem.missing@bank.az";
        String token = registerAndLogin(email);

        mockMvc.perform(post(ACCOUNTS_URL).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(new CreateAccountRequest(Currency.AZN))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE_PATH).value(ErrorCode.IDEMPOTENCY_KEY_MISSING.getCode()));

        assertThat(accountRepository.findAllByUserIdOrderByIdAsc(userId(email))).isEmpty();
    }

    @Test
    void create_badKeyFormat_returnsKeyInvalid() throws Exception {
        String email = "idem.invalid@bank.az";
        String token = registerAndLogin(email);

        create(token, "bad key!", Currency.AZN)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE_PATH).value(ErrorCode.IDEMPOTENCY_KEY_INVALID.getCode()));

        assertThat(accountRepository.findAllByUserIdOrderByIdAsc(userId(email))).isEmpty();
    }

    @Test
    void create_sameKeySameBodyTwice_createsOneAccountAndReplays() throws Exception {
        String email = "idem.replay@bank.az";
        String token = registerAndLogin(email);
        String key = newKey();

        MockHttpServletResponse first = create(token, key, Currency.AZN)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyAspect.REPLAYED_HEADER))
                .andReturn().getResponse();
        MockHttpServletResponse second = create(token, key, Currency.AZN)
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyAspect.REPLAYED_HEADER, "true"))
                .andReturn().getResponse();

        Integer firstId = JsonPath.read(first.getContentAsString(), ID_PATH);
        Integer secondId = JsonPath.read(second.getContentAsString(), ID_PATH);
        assertThat(secondId).isEqualTo(firstId);
        assertThat(accountRepository.findAllByUserIdOrderByIdAsc(userId(email))).hasSize(1);
    }

    @Test
    void create_sameKeyOtherBody_returnsKeyReused() throws Exception {
        String email = "idem.reused@bank.az";
        String token = registerAndLogin(email);
        String key = newKey();

        create(token, key, Currency.AZN)
                .andExpect(status().isCreated());
        create(token, key, Currency.USD)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath(CODE_PATH).value(ErrorCode.IDEMPOTENCY_KEY_REUSED.getCode()));

        assertThat(accountRepository.findAllByUserIdOrderByIdAsc(userId(email))).hasSize(1);
    }

    @Test
    void create_sameKeyOtherUser_createsSeparateAccount() throws Exception {
        String firstToken = registerAndLogin("idem.first@bank.az");
        String secondToken = registerAndLogin("idem.second@bank.az");
        String key = newKey();

        String first = create(firstToken, key, Currency.AZN)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String second = create(secondToken, key, Currency.AZN)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyAspect.REPLAYED_HEADER))
                .andReturn().getResponse().getContentAsString();

        Integer firstId = JsonPath.read(first, ID_PATH);
        Integer secondId = JsonPath.read(second, ID_PATH);
        assertThat(secondId).isNotEqualTo(firstId);
    }

    @Test
    void create_keyInProgress_returnsRequestInProgress() throws Exception {
        String email = "idem.progress@bank.az";
        String token = registerAndLogin(email);
        String key = newKey();
        create(token, key, Currency.AZN)
                .andExpect(status().isCreated());
        IdempotencyKey saved = idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId(email), key).orElseThrow();
        saved.setStatus(IdempotencyStatus.IN_PROGRESS);
        idempotencyKeyRepository.save(saved);

        create(token, key, Currency.AZN)
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE_PATH).value(ErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS.getCode()));

        assertThat(accountRepository.findAllByUserIdOrderByIdAsc(userId(email))).hasSize(1);
    }

    @Test
    void create_failedRequest_doesNotKeepKey() throws Exception {
        String email = "idem.failed@bank.az";
        String token = registerAndLogin(email);
        String key = newKey();

        create(token, key, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE_PATH).value(ErrorCode.VALIDATION_ERROR.getCode()));
        assertThat(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId(email), key)).isEmpty();

        create(token, key, Currency.AZN)
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyAspect.REPLAYED_HEADER));

        assertThat(accountRepository.findAllByUserIdOrderByIdAsc(userId(email))).hasSize(1);
    }

    private ResultActions create(String token, String key, Currency currency) throws Exception {
        return mockMvc.perform(post(ACCOUNTS_URL).header(HttpHeaders.AUTHORIZATION, token).header(IdempotencyAspect.HEADER, key)
                .contentType(MediaType.APPLICATION_JSON).content(json(new CreateAccountRequest(currency))));
    }

    private String registerAndLogin(String email) throws Exception {
        RegisterRequest register = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, email, SeedData.PASSWORD);
        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(register)))
                .andExpect(status().isCreated());
        return login(email);
    }

    private Long userId(String email) {
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    private String newKey() {
        return UUID.randomUUID().toString();
    }
}
