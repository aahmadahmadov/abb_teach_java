package com.spring_boot.payment_ms.integration;

import com.spring_boot.payment_ms.config.OpenApiConfig;
import com.spring_boot.payment_ms.config.PaginationProperties;
import com.spring_boot.payment_ms.enums.ErrorCode;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.spring_boot.payment_ms.TestData.LOCALES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OpenApiFeatureTest extends IntegrationTestBase {

    private static final String CREATE = "$.paths['" + PAYMENTS_URL + "'].post";
    private static final String PAYMENT_RESPONSE_REF = "#/components/schemas/PaymentResponse";
    private static final String ERROR_RESPONSE_REF = "#/components/schemas/ErrorResponse";
    private static final String SIZE_PARAM = "size";

    @Autowired
    private MessageSource messageSource;

    @Autowired
    private PaginationProperties paginationProperties;

    @ParameterizedTest
    @MethodSource(LOCALES)
    void apiDocs_everyLanguage_resolvesTextsAndKeepsBearerSecurity(Locale locale) throws Exception {
        mockMvc.perform(get("/v3/api-docs").header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("\"api."))))
                .andExpect(jsonPath("$.info.title").value(text("api.info.title", locale)))
                .andExpect(jsonPath("$.info.description").value(containsString(ErrorCode.ACCOUNT_CIRCUIT_OPEN.getCode())))
                .andExpect(jsonPath("$.components.schemas.PaymentResponse.properties.id.description").value(text("api.schema.paymentResponse.id", locale)))
                .andExpect(jsonPath("$.components.securitySchemes." + OpenApiConfig.BEARER_AUTH + ".description").value(text("api.security.bearer", locale)))
                .andExpect(jsonPath("$.security[0]." + OpenApiConfig.BEARER_AUTH).exists())
                .andExpect(jsonPath(CREATE + ".summary").value(text("api.payment.create.summary", locale)))
                .andExpect(jsonPath(CREATE + ".security").doesNotExist());
    }

    @Test
    void apiDocs_everyOperation_listsAuthAndInternalErrors() throws Exception {
        List<String> problems = new ArrayList<>();
        List<ErrorCode> automatic = List.of(ErrorCode.UNAUTHORIZED, ErrorCode.TOKEN_INVALID, ErrorCode.INTERNAL_ERROR);

        for (Map.Entry<String, JsonNode> path : apiDocs(Locale.of("az")).path("paths").properties()) {
            for (Map.Entry<String, JsonNode> operation : path.getValue().properties()) {
                String description = operation.getValue().path("description").asString();
                JsonNode responses = operation.getValue().path("responses");

                for (ErrorCode errorCode : automatic) {
                    String status = String.valueOf(errorCode.getStatus().value());
                    if (!description.contains(errorCode.getCode()) || !responses.path(status).path("description").asString().contains(errorCode.getCode())) {
                        problems.add(path.getKey() + " " + operation.getKey() + " has no " + errorCode.getCode());
                    }
                }
            }
        }

        assertThat(problems).isEmpty();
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
    void apiDocs_everyOperationAndField_isDocumented() throws Exception {
        JsonNode docs = apiDocs(Locale.of("az"));
        List<String> problems = new ArrayList<>();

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
    void apiDocs_operations_haveIdsAndOnlyRealSuccessStatus() throws Exception {
        JsonNode paths = apiDocs(Locale.of("az")).path("paths");

        JsonNode create = paths.path(PAYMENTS_URL).path("post");
        JsonNode getById = paths.path(PAYMENTS_URL + "/{id}").path("get");
        JsonNode list = paths.path(PAYMENTS_URL).path("get");

        assertThat(create.path("operationId").asString()).isEqualTo("createPayment");
        assertThat(getById.path("operationId").asString()).isEqualTo("getPaymentById");
        assertThat(list.path("operationId").asString()).isEqualTo("getPaymentsByAccountNumber");

        assertSuccess(create, PAYMENT_RESPONSE_REF, HttpStatus.CREATED, HttpStatus.ACCEPTED);
        assertSuccess(getById, PAYMENT_RESPONSE_REF, HttpStatus.OK);
        assertSuccess(list, "#/components/schemas/CursorPageResponsePaymentResponse", HttpStatus.OK);
    }

    @Test
    void apiDocs_createPayment_requiresIdempotencyKeyAndListsIdempotencyErrors() throws Exception {
        JsonNode create = apiDocs(Locale.of("az")).path("paths").path(PAYMENTS_URL).path("post");
        JsonNode list = apiDocs(Locale.of("az")).path("paths").path(PAYMENTS_URL).path("get");

        JsonNode keyHeader = null;
        for (JsonNode parameter : create.path("parameters")) {
            if (IdempotencyAspect.HEADER.equals(parameter.path("name").asString())) {
                keyHeader = parameter;
            }
        }

        assertThat(keyHeader).isNotNull();
        assertThat(keyHeader.path("in").asString()).isEqualTo("header");
        assertThat(keyHeader.path("required").asBoolean()).isTrue();
        assertThat(create.path("description").asString()).contains(
                ErrorCode.IDEMPOTENCY_KEY_MISSING.getCode(), ErrorCode.IDEMPOTENCY_KEY_INVALID.getCode(),
                ErrorCode.IDEMPOTENCY_KEY_REUSED.getCode(), ErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS.getCode());
        assertThat(create.path("responses").has(String.valueOf(ErrorCode.IDEMPOTENCY_KEY_REUSED.getStatus().value()))).isTrue();
        assertThat(list.path("parameters").toString()).doesNotContain(IdempotencyAspect.HEADER);
    }

    private void assertSuccess(JsonNode operation, String schemaRef, HttpStatus... statuses) {
        Set<String> successCodes = new HashSet<>();
        for (String code : operation.path("responses").propertyNames()) {
            if (HttpStatus.valueOf(Integer.parseInt(code)).is2xxSuccessful()) {
                successCodes.add(code);
            }
        }

        List<String> expectedCodes = new ArrayList<>();
        for (HttpStatus status : statuses) {
            expectedCodes.add(String.valueOf(status.value()));
        }

        assertThat(successCodes).containsExactlyInAnyOrderElementsOf(expectedCodes);
        assertThat(operation.path("responses").path(expectedCodes.get(0)).path("content").toString()).contains(schemaRef);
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

            if (isError && !ERROR_RESPONSE_REF.equals(ref)) {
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

    private String text(String key, Locale locale) {
        return messageSource.getMessage(key, null, locale);
    }
}
