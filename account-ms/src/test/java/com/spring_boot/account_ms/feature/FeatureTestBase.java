package com.spring_boot.account_ms.feature;

import com.jayway.jsonpath.JsonPath;
import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestcontainersConfig;
import com.spring_boot.account_ms.dto.request.LoginRequest;
import com.spring_boot.account_ms.security.jwt.JwtService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.Locale;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
abstract class FeatureTestBase {

    protected static final String LOGIN_URL = "/api/auth/login";
    protected static final String REGISTER_URL = "/api/auth/register";
    protected static final String MY_ACCOUNTS_URL = "/api/accounts/my";
    protected static final String BY_NUMBER_URL = "/api/accounts/by-number/{accountNumber}";
    protected static final String DEBIT_URL = BY_NUMBER_URL + "/debit";
    protected static final String USERS_URL = "/api/users";
    protected static final String ACCESS_TOKEN_PATH = "$.accessToken";

    protected static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected MessageSource messageSource;

    protected String login(String email) throws Exception {
        String body = mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest(email, SeedData.PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return bearer(JsonPath.read(body, ACCESS_TOKEN_PATH));
    }

    protected String bearer(String token) {
        return JwtService.BEARER + " " + token;
    }

    protected String json(Object body) {
        return JSON.writeValueAsString(body);
    }

    protected String text(String key, Locale locale, Object... args) {
        return messageSource.getMessage(key, args, locale);
    }
}
