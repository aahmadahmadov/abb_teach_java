package com.spring_boot.payment_ms.integration;

import com.jayway.jsonpath.JsonPath;
import com.spring_boot.payment_ms.config.OpenApiConfig;
import com.spring_boot.payment_ms.config.PaginationProperties;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.enums.ValidationMessage;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.LOCALES;
import static com.spring_boot.payment_ms.TestData.TOKEN;
import static com.spring_boot.payment_ms.TestData.UNKNOWN_PAYMENT_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentApiFeatureTest extends IntegrationTestBase {

    private static final String PAYMENT_RESPONSE_REF = "#/components/schemas/PaymentResponse";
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

        MvcResult created = mockMvc.perform(post(PAYMENTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentJson(Currency.AZN)))
                .andExpect(status().isCreated())
                .andReturn();
        Long id = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.id")).longValue();

        mockMvc.perform(get(PAYMENTS_URL + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.accountNumber").value(ACCOUNT_NUMBER))
                .andExpect(jsonPath("$.amount").value(AMOUNT.doubleValue()))
                .andExpect(jsonPath("$.status").value(PaymentStatus.COMPLETED.name()));

        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void getById_unknownId_returns404InChosenLanguage(Locale locale) throws Exception {
        String expected = messageSource.getMessage(ErrorCode.PAYMENT_NOT_FOUND.getMessageKey(), new Object[]{String.valueOf(UNKNOWN_PAYMENT_ID)}, locale);

        mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID).header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(HttpStatus.NOT_FOUND.value()))
                .andExpect(jsonPath("$.code").value(ErrorCode.PAYMENT_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value(expected));
    }

    @Test
    void getById_idNotNumber_returns400() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL + "/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.TYPE_MISMATCH.getCode()));
    }

    @Test
    void list_noAccountNumber_returns400() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.MISSING_PARAMETER.getCode()));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void list_invalidAccountNumber_returns400InChosenLanguage(Locale locale) throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, INVALID_ACCOUNT_NUMBER).header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.accountNumber").value(validationText(ValidationMessage.ACCOUNT_NUMBER_PATTERN, locale)));
    }

    @Test
    void list_followNextCursor_returnsEveryPaymentOnceNewestFirst() throws Exception {
        stubAccount(AccountStatus.ACTIVE, Currency.AZN);
        stubDebitOk();

        List<Long> createdIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            MvcResult created = mockMvc.perform(post(PAYMENTS_URL).contentType(MediaType.APPLICATION_JSON).content(paymentJson(Currency.AZN)))
                    .andExpect(status().isCreated())
                    .andReturn();
            createdIds.add(((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.id")).longValue());
        }

        List<Long> seenIds = new ArrayList<>();
        String cursor = null;
        boolean hasNext = true;

        while (hasNext) {
            MockHttpServletRequestBuilder request = get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER).param(SIZE_PARAM, "2");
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
    void list_invalidCursor_returns400() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER).param(CURSOR_PARAM, "not-a-cursor!"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_CURSOR.getCode()));
    }

    @Test
    void list_sizeZero_returns400() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param(ACCOUNT_NUMBER_PARAM, ACCOUNT_NUMBER).param(SIZE_PARAM, "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.size").exists());
    }

    @Test
    void create_invalidAccountNumber_returns400WithFieldError() throws Exception {
        mockMvc.perform(post(PAYMENTS_URL)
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
        MvcResult result = mockMvc.perform(get(PAYMENTS_URL + "/" + UNKNOWN_PAYMENT_ID))
                .andExpect(status().isNotFound())
                .andReturn();

        String header = result.getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        assertThat(header).isNotBlank();
        assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.requestId")).isEqualTo(header);
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void create_invalidBody_returns400InChosenLanguage(Locale locale) throws Exception {
        mockMvc.perform(post(PAYMENTS_URL)
                        .param("lang", locale.getLanguage())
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
    void create_formUrlEncoded_returns415() throws Exception {
        mockMvc.perform(post(PAYMENTS_URL).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("accountNumber=" + ACCOUNT_NUMBER))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNSUPPORTED_MEDIA_TYPE.getCode()));

        ACCOUNT_MS.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void anyRequest_langOnlySeparator_returnsNormalJsonError() throws Exception {
        mockMvc.perform(get(PAYMENTS_URL).param("lang", "-"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCode.MISSING_PARAMETER.getCode()));
    }

    @Test
    void apiDocs_sizeParameter_showsConfigDefaultAndMaximum() throws Exception {
        JsonNode size = null;
        for (JsonNode parameter : apiDocs(Locale.of("az")).path("paths").path(PAYMENTS_URL).path("get").path("parameters")) {
            if (SIZE_PARAM.equals(parameter.path("name").asString())) {
                size = parameter.path("schema");
            }
        }

        assertThat(size).isNotNull();
        assertThat(size.path("default").asInt()).isEqualTo(paginationProperties.defaultSize());
        assertThat(size.path("maximum").asInt()).isEqualTo(paginationProperties.maxSize());
    }

    @Test
    void create_unknownEnumValue_returns400() throws Exception {
        mockMvc.perform(post(PAYMENTS_URL).contentType(MediaType.APPLICATION_JSON).content("{\"currency\":\"XYZ\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.MALFORMED_REQUEST.getCode()));
    }

    @ParameterizedTest
    @MethodSource(LOCALES)
    void apiDocs_everyTextIsResolvedInChosenLanguage(Locale locale) throws Exception {
        JsonNode docs = apiDocs(locale);

        assertThat(docs.toString()).doesNotContain("\"api.");
        assertThat(docs.path("info").path("title").asString()).isEqualTo(messageSource.getMessage("api.info.title", null, locale));
        assertThat(docs.path("components").path("schemas").path("PaymentResponse").path("properties").path("id").path("description").asString())
                .isEqualTo(messageSource.getMessage("api.schema.payment.id", null, locale));
        assertThat(docs.path("paths").path(PAYMENTS_URL).path("post").path("summary").asString())
                .isEqualTo(messageSource.getMessage("api.payment.create.summary", null, locale));
        assertThat(docs.path("info").path("description").asString())
                .contains(ErrorCode.ACCOUNT_CIRCUIT_OPEN.getCode(), ErrorCode.INVALID_CURSOR.getCode());
    }

    @Test
    void apiDocs_everyOperationAndFieldIsDocumented() throws Exception {
        JsonNode docs = apiDocs(Locale.of("az"));
        List<String> problems = new ArrayList<>();

        assertThat(docs.path("components").path("securitySchemes").has(OpenApiConfig.BEARER_AUTH)).isTrue();
        assertThat(docs.path("security").toString()).contains(OpenApiConfig.BEARER_AUTH);

        for (Map.Entry<String, JsonNode> path : docs.path("paths").properties()) {
            for (Map.Entry<String, JsonNode> operation : path.getValue().properties()) {
                checkOperation(path.getKey() + " " + operation.getKey(), operation.getValue(), problems);
            }
        }

        for (Map.Entry<String, JsonNode> schema : docs.path("components").path("schemas").properties()) {
            for (Map.Entry<String, JsonNode> property : schema.getValue().path("properties").properties()) {
                if (property.getValue().path("description").asString().isBlank()) {
                    problems.add(schema.getKey() + "." + property.getKey() + " has no description");
                }
            }
        }

        assertThat(problems).isEmpty();
    }

    @Test
    void apiDocs_operationsHaveIdsAndOnlyRealSuccessStatus() throws Exception {
        JsonNode paths = apiDocs(Locale.of("az")).path("paths");

        JsonNode create = paths.path(PAYMENTS_URL).path("post");
        JsonNode getById = paths.path(PAYMENTS_URL + "/{id}").path("get");
        JsonNode list = paths.path(PAYMENTS_URL).path("get");

        assertThat(create.path("operationId").asString()).isEqualTo("createPayment");
        assertThat(getById.path("operationId").asString()).isEqualTo("getPaymentById");
        assertThat(list.path("operationId").asString()).isEqualTo("getPaymentsByAccountNumber");

        assertSuccess(create, HttpStatus.CREATED, PAYMENT_RESPONSE_REF);
        assertSuccess(getById, HttpStatus.OK, PAYMENT_RESPONSE_REF);
        assertSuccess(list, HttpStatus.OK, "#/components/schemas/CursorPageResponsePaymentResponse");
    }

    private void assertSuccess(JsonNode operation, HttpStatus status, String schemaRef) {
        Set<String> successCodes = new HashSet<>();
        for (String code : operation.path("responses").propertyNames()) {
            if (HttpStatus.valueOf(Integer.parseInt(code)).is2xxSuccessful()) {
                successCodes.add(code);
            }
        }

        String expectedCode = String.valueOf(status.value());
        assertThat(successCodes).containsExactly(expectedCode);
        assertThat(operation.path("responses").path(expectedCode).path("content").toString()).contains(schemaRef);
    }

    private void checkOperation(String name, JsonNode operation, List<String> problems) {
        if (operation.path("summary").asString().isBlank()) {
            problems.add(name + " has no summary");
        }

        if (operation.path("description").asString().isBlank()) {
            problems.add(name + " has no description");
        }

        String parameters = operation.path("parameters").toString();
        if (!parameters.contains(HttpHeaders.ACCEPT_LANGUAGE) || !parameters.contains(RequestIdFilter.REQUEST_ID_HEADER)) {
            problems.add(name + " has no global headers");
        }

        for (JsonNode parameter : operation.path("parameters")) {
            if (parameter.path("description").asString().isBlank()) {
                problems.add(name + " parameter " + parameter.path("name").asString() + " has no description");
            }
        }

        for (Map.Entry<String, JsonNode> response : operation.path("responses").properties()) {
            boolean isError = HttpStatus.valueOf(Integer.parseInt(response.getKey())).isError();
            String ref = response.getValue().path("content").path(MediaType.APPLICATION_JSON_VALUE).path("schema").path("$ref").asString();

            if (isError && !"#/components/schemas/ErrorResponse".equals(ref)) {
                problems.add(name + " " + response.getKey() + " does not use ErrorResponse");
            }
        }
    }

    private JsonNode apiDocs(Locale locale) throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs").header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return new JsonMapper().readTree(json);
    }

    private String validationText(ValidationMessage validationMessage, Locale locale) {
        String key = validationMessage.getKey().replace("{", "").replace("}", "");
        return messageSource.getMessage(key, null, locale);
    }
}
