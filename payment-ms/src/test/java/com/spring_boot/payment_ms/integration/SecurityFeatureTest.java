package com.spring_boot.payment_ms.integration;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.Role;
import com.spring_boot.payment_ms.security.AuthUser;
import com.spring_boot.payment_ms.security.UserMdcFilter;
import com.spring_boot.payment_ms.security.jwt.JwtAuthUserConverter;
import com.spring_boot.payment_ms.security.jwt.JwtProperties;
import com.spring_boot.payment_ms.security.jwt.ServiceTokenProvider;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.spring_boot.payment_ms.TestData.LOCALES;
import static com.spring_boot.payment_ms.TestData.UNKNOWN_PAYMENT_ID;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityFeatureTest extends IntegrationTestBase {

    private static final String UNKNOWN_ROLE = "SUPERUSER";
    private static final String GARBAGE_TOKEN = OAuth2AccessToken.TokenType.BEARER.getValue() + " not-a-jwt";

    @Autowired
    private MessageSource messageSource;

    @Autowired
    private ServiceTokenProvider serviceTokenProvider;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private SecurityFilterChain securityFilterChain;

    @Autowired
    private FilterRegistrationBean<UserMdcFilter> userMdcFilterRegistration;

    @Value("${spring.application.name}")
    private String applicationName;

    @Test
    void userMdcFilter_securityChain_runsRightAfterBearerFilterAndNotAsServletFilter() {
        List<Class<?>> filters = new ArrayList<>();
        for (Filter filter : securityFilterChain.getFilters()) {
            filters.add(filter.getClass());
        }

        int bearerIndex = filters.indexOf(BearerTokenAuthenticationFilter.class);

        assertThat(bearerIndex).isNotNegative();
        assertThat(filters.indexOf(UserMdcFilter.class)).isEqualTo(bearerIndex + 1);
        assertThat(userMdcFilterRegistration.isEnabled()).isFalse();
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void anyEndpoint_noToken_returnsUnauthorizedInChosenLanguage(Locale locale) throws Exception {
        mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID).header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()))
                .andExpect(jsonPath("$.message").value(messageSource.getMessage(ErrorCode.UNAUTHORIZED.getMessageKey(), null, locale)));
    }

    @Test
    void createPayment_noToken_returnsUnauthorizedWithoutCallingAccountMs() throws Exception {
        mockMvc.perform(post(PAYMENTS_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void anyEndpoint_garbageToken_returnsUnauthorizedTokenInvalid(Locale locale) throws Exception {
        mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, GARBAGE_TOKEN)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOKEN_INVALID.getCode()))
                .andExpect(jsonPath("$.message").value(messageSource.getMessage(ErrorCode.TOKEN_INVALID.getMessageKey(), null, locale)));
    }

    @Test
    void anyEndpoint_unknownRoleClaim_returnsUnauthorizedTokenInvalid() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID).header(HttpHeaders.AUTHORIZATION, token(UNKNOWN_ROLE, USER_ID)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOKEN_INVALID.getCode()));
    }

    @Test
    void anyEndpoint_validToken_passesSecurity() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID).header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.PAYMENT_NOT_FOUND.getCode()));
    }

    @Test
    void getById_serviceToken_returnsForbiddenAccessDenied() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID).header(HttpHeaders.AUTHORIZATION, serviceToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));
    }

    @Test
    void apiDocs_noToken_isPublic() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void serviceTokenProvider_bearer_decodesWithAppDecoderAsServiceWithoutUserId() {
        String bearer = serviceTokenProvider.bearer();
        String prefix = OAuth2AccessToken.TokenType.BEARER.getValue() + " ";

        assertThat(bearer).startsWith(prefix);
        Jwt jwt = jwtDecoder.decode(bearer.substring(prefix.length()));

        assertThat(jwt.getSubject()).isEqualTo(applicationName);
        assertThat(jwt.getClaimAsString(JwtAuthUserConverter.CLAIM_ROLE)).isEqualTo(Role.SERVICE.name());
        assertThat(jwt.hasClaim(JwtAuthUserConverter.CLAIM_USER_ID)).isFalse();
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(jwtProperties.serviceTokenExpiration());
        assertThat(new JwtAuthUserConverter().convert(jwt).getPrincipal()).isEqualTo(new AuthUser(null, applicationName, Role.SERVICE));
    }
}
