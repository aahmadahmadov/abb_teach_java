package com.spring_boot.account_ms.feature;

import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.request.LoginRequest;
import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.enums.ValidationMessage;
import com.spring_boot.account_ms.security.jwt.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.Locale;
import java.util.Map;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthFeatureTest extends FeatureTestBase {

    private static final String SPACED_EMAIL = " New@Bank.az ";

    @Test
    void register_newUser_returnsCreatedUserWithUserRole() throws Exception {
        RegisterRequest request = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, "Auth.Feature@Bank.az", SeedData.PASSWORD);

        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("auth.feature@bank.az"))
                .andExpect(jsonPath("$.role").value(Role.USER.name()))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void register_emailWithSpaces_storesNormalizedEmailAndLoginWorks() throws Exception {
        Map<String, String> register = Map.of("firstName", TestData.FIRST_NAME, "lastName", TestData.LAST_NAME,
                "email", SPACED_EMAIL, "password", SeedData.PASSWORD);
        Map<String, String> login = Map.of("email", SPACED_EMAIL, "password", SeedData.PASSWORD);

        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(register)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("new@bank.az"));

        mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON).content(json(login)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(ACCESS_TOKEN_PATH).value(not(blankOrNullString())));
    }

    @Test
    void register_missingEmail_returnsValidationError() throws Exception {
        RegisterRequest request = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, null, SeedData.PASSWORD);

        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void register_weakPassword_returnsValidationError() throws Exception {
        RegisterRequest request = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, "weak.password@bank.az", "abcdefgh");

        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void login_missingEmail_returnsValidationError() throws Exception {
        LoginRequest request = new LoginRequest(null, SeedData.PASSWORD);

        mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void register_existingEmail_returnsConflict() throws Exception {
        RegisterRequest request = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, SeedData.AYSEL_EMAIL, SeedData.PASSWORD);

        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.USER_EMAIL_EXISTS.getCode()));
    }

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void register_blankFirstName_returnsValidationErrorInRequestedLanguage(Locale locale) throws Exception {
        RegisterRequest request = new RegisterRequest("", TestData.LAST_NAME, "validation@bank.az", SeedData.PASSWORD);
        String requiredKey = ValidationMessage.REQUIRED.getKey().replaceAll("[{}]", "");

        mockMvc.perform(post(REGISTER_URL).param("lang", locale.getLanguage())
                        .contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.message").value(text(ErrorCode.VALIDATION_ERROR.getMessageKey(), locale)))
                .andExpect(jsonPath("$.errors.firstName").value(text(requiredKey, locale)));
    }

    @Test
    void register_brokenJson_returnsMalformedRequest() throws Exception {
        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.MALFORMED_REQUEST.getCode()));
    }

    @Test
    void login_wrongPassword_returnsUnauthorized() throws Exception {
        LoginRequest request = new LoginRequest(SeedData.AYSEL_EMAIL, "Wrong1234");

        mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_CREDENTIALS.getCode()));
    }

    @Test
    void register_formUrlEncoded_returnsUnsupportedMediaType() throws Exception {
        mockMvc.perform(post(REGISTER_URL).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("email=a@bank.az"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNSUPPORTED_MEDIA_TYPE.getCode()));
    }

    @Test
    void login_garbageBearerHeader_stillReturnsToken() throws Exception {
        LoginRequest request = new LoginRequest(SeedData.AYSEL_EMAIL, SeedData.PASSWORD);

        mockMvc.perform(post(LOGIN_URL).header(HttpHeaders.AUTHORIZATION, bearer("not-a-token"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(ACCESS_TOKEN_PATH).value(not(blankOrNullString())));
    }

    @Test
    void login_validCredentials_returnsBearerToken() throws Exception {
        LoginRequest request = new LoginRequest(SeedData.AYSEL_EMAIL, SeedData.PASSWORD);

        mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(ACCESS_TOKEN_PATH).value(not(blankOrNullString())))
                .andExpect(jsonPath("$.tokenType").value(JwtService.BEARER))
                .andExpect(jsonPath("$.expiresIn").isNumber());
    }
}
