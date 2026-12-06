package com.spring_boot.payment_ms.integration;

import com.jayway.jsonpath.JsonPath;
import com.spring_boot.payment_ms.config.PaginationProperties;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.enums.ValidationMessage;
import com.spring_boot.payment_ms.idempotency.IdempotencyAspect;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.LOCALES;
import static com.spring_boot.payment_ms.TestData.OTHER_USER_ID;
import static com.spring_boot.payment_ms.TestData.UNKNOWN_PAYMENT_ID;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentApiFeatureTest extends IntegrationTestBase {

    private static final String ACCOUNT_NUMBER_PARAM = "accountNumber";
    private static final String CURSOR_PARAM = "cursor";
    private static final String SIZE_PARAM = "size";
    private static final String INVALID_ACCOUNT_NUMBER = "AZ123";

    @Autowired
    private MessageSource messageSource;

    @Autowired
    private PaginationProperties paginationProperties;

    @Test
    void paymentFlow_createGetAndList_works() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        String token = userToken(USER_ID);

        MvcResult created = postPayment(token, newKey(), paymentJson(Currency.AZN))
                .andExpect(status().isCreated())
                .andReturn();
        Long id = readId(created);

        mockMvc.perform(get(PAYMENTS_URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.accountNumber").value(ACCOUNT_NUMBER))
                .andExpect(jsonPath("$.amount").value(AMOUNT.doubleValue()))
                .andExpect(jsonPath("$.status").value(PaymentStatus.COMPLETED.name()));

        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id));
    }

    @Test
    void getById_otherUsersPayment_returnsNotFound() throws Exception {
        Payment payment = savePayment(PaymentStatus.COMPLETED, USER_ID);
        String expected = messageSource.getMessage(ErrorCode.PAYMENT_NOT_FOUND.getMessageKey(), new Object[]{String.valueOf(payment.getId())}, Locale.of("az"));

        mockMvc.perform(get(PAYMENTS_URL + "/" + payment.getId()).header(HttpHeaders.AUTHORIZATION, userToken(OTHER_USER_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.PAYMENT_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value(expected));
    }

    @Test
    void getById_adminAndOtherUsersPayment_returnsOk() throws Exception {
        Payment payment = savePayment(PaymentStatus.COMPLETED, USER_ID);

        mockMvc.perform(get(PAYMENTS_URL + "/" + payment.getId()).header(HttpHeaders.AUTHORIZATION, adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(payment.getId()));
    }

    @Test
    void list_user_returnsOnlyOwnPayments() throws Exception {
        Payment own = savePayment(PaymentStatus.COMPLETED, USER_ID);
        Payment otherUsers = savePayment(PaymentStatus.COMPLETED, OTHER_USER_ID);

        List<Number> ownIds = listIds(userToken(USER_ID));
        List<Number> otherUserIds = listIds(userToken(OTHER_USER_ID));

        assertThat(ownIds).contains(own.getId().intValue()).doesNotContain(otherUsers.getId().intValue());
        assertThat(otherUserIds).contains(otherUsers.getId().intValue()).doesNotContain(own.getId().intValue());
    }

    @Test
    void list_admin_returnsEveryUsersPayments() throws Exception {
        Payment own = savePayment(PaymentStatus.COMPLETED, USER_ID);
        Payment otherUsers = savePayment(PaymentStatus.COMPLETED, OTHER_USER_ID);

        List<Number> ids = listIds(adminToken());

        assertThat(ids).contains(own.getId().intValue(), otherUsers.getId().intValue());
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void getById_unknownId_returnsNotFoundInChosenLanguage(Locale locale) throws Exception {
        String expected = messageSource.getMessage(ErrorCode.PAYMENT_NOT_FOUND.getMessageKey(), new Object[]{String.valueOf(UNKNOWN_PAYMENT_ID)}, locale);

        mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID).header(HttpHeaders.AUTHORIZATION, adminToken()).header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(HttpStatus.NOT_FOUND.value()))
                .andExpect(jsonPath("$.code").value(ErrorCode.PAYMENT_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value(expected));
    }

    @Test
    void getById_idNotNumber_returnsBadRequest() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL + "/abc").header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.TYPE_MISMATCH.getCode()));
    }

    @Test
    void list_noAccountNumber_returnsBadRequest() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.MISSING_PARAMETER.getCode()));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void list_invalidAccountNumber_returnsBadRequestInChosenLanguage(Locale locale) throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, INVALID_ACCOUNT_NUMBER)
                        .header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)).header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.accountNumber").value(validationText(ValidationMessage.ACCOUNT_NUMBER_PATTERN, locale)));
    }

    @Test
    void list_followNextCursor_returnsEveryPaymentOnceNewestFirst() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        String token = userToken(USER_ID);

        List<Long> createdIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            MvcResult created = postPayment(token, newKey(), paymentJson(Currency.AZN))
                    .andExpect(status().isCreated())
                    .andReturn();
            createdIds.add(readId(created));
        }

        List<Long> seenIds = new ArrayList<>();
        String cursor = null;
        boolean hasNext = true;

        while (hasNext) {
            MockHttpServletRequestBuilder request = get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER).param(SIZE_PARAM, "2")
                    .header(HttpHeaders.AUTHORIZATION, token);
            if (cursor != null) {
                request.param(CURSOR_PARAM, cursor);
            }

            String json = mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            List<Number> pageIds = JsonPath.read(json, "$.content[*].id");
            assertThat(pageIds.size()).isLessThanOrEqualTo(2);
            for (Number pageId : pageIds) {
                seenIds.add(pageId.longValue());
            }

            hasNext = JsonPath.read(json, "$.hasNext");
            cursor = JsonPath.read(json, "$.nextCursor");
        }

        assertThat(cursor).isNull();
        assertThat(seenIds).doesNotHaveDuplicates().containsAll(createdIds);
        assertThat(seenIds).isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    void list_invalidCursor_returnsBadRequest() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER).param(CURSOR_PARAM, "not-a-cursor!")
                        .header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_CURSOR.getCode()));
    }

    @Test
    void list_sizeZero_returnsBadRequest() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER).param(SIZE_PARAM, "0")
                        .header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.size").exists());
    }

    @Test
    void create_invalidAccountNumber_returnsBadRequestWithFieldError() throws Exception {
        mockMvc.perform(post(PAYMENTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, userToken(USER_ID))
                        .header(IdempotencyAspect.HEADER, newKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountNumber\":\"" + INVALID_ACCOUNT_NUMBER + "\",\"amount\":" + AMOUNT + ",\"currency\":\"AZN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.accountNumber").value(validationText(ValidationMessage.ACCOUNT_NUMBER_PATTERN, Locale.of("az"))))
                .andExpect(jsonPath("$.errors.amount").doesNotExist());

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void error_requestIdInBody_equalsResponseHeader() throws Exception {
        MvcResult result = mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID).header(HttpHeaders.AUTHORIZATION, adminToken()))
                .andExpect(status().isNotFound())
                .andReturn();

        String header = result.getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(header).isNotBlank();
        assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.requestId")).isEqualTo(header);
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void create_invalidBody_returnsBadRequestInChosenLanguage(Locale locale) throws Exception {
        mockMvc.perform(post(PAYMENTS_URL)
                        .param("lang", locale.getLanguage())
                        .header(HttpHeaders.AUTHORIZATION, userToken(USER_ID))
                        .header(IdempotencyAspect.HEADER, newKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountNumber\":\"AZ123\",\"currency\":\"AZN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.message").value(messageSource.getMessage(ErrorCode.VALIDATION_ERROR.getMessageKey(), null, locale)))
                .andExpect(jsonPath("$.errors.amount").value(validationText(ValidationMessage.REQUIRED, locale)))
                .andExpect(jsonPath("$.errors.accountNumber").value(validationText(ValidationMessage.ACCOUNT_NUMBER_PATTERN, locale)));

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void create_formUrlEncoded_returnsUnsupportedMediaType() throws Exception {
        mockMvc.perform(post(PAYMENTS_URL).header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)).header(IdempotencyAspect.HEADER, newKey())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).content("accountNumber=" + ACCOUNT_NUMBER))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNSUPPORTED_MEDIA_TYPE.getCode()));

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void anyRequest_langOnlySeparator_returnsNormalJsonError() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param("lang", "-").header(HttpHeaders.AUTHORIZATION, userToken(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCode.MISSING_PARAMETER.getCode()));
    }

    @Test
    void create_unknownEnumValue_returnsBadRequest() throws Exception {
        postPayment(userToken(USER_ID), newKey(), "{\"currency\":\"XYZ\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.MALFORMED_REQUEST.getCode()));
    }

    private List<Number> listIds(String token) throws Exception {
        String json = mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER)
                        .param(SIZE_PARAM, String.valueOf(paginationProperties.maxSize()))
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(json, "$.content[*].id");
    }

    private String validationText(ValidationMessage validationMessage, Locale locale) {
        String key = validationMessage.getKey().replace("{", "").replace("}", "");
        return messageSource.getMessage(key, null, locale);
    }
}
