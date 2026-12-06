package com.spring_boot.payment_ms.config;

import com.spring_boot.payment_ms.dto.response.ErrorResponse;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.idempotency.IdempotencyAspect;
import com.spring_boot.payment_ms.idempotency.Idempotent;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiLocaleCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Configuration
@RequiredArgsConstructor
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";

    private static final List<ErrorCode> IDEMPOTENCY_ERROR_CODES = List.of(ErrorCode.IDEMPOTENCY_KEY_MISSING, ErrorCode.IDEMPOTENCY_KEY_INVALID,
            ErrorCode.IDEMPOTENCY_KEY_REUSED, ErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS);

    private static final List<ErrorCode> AUTH_ERROR_CODES = List.of(ErrorCode.UNAUTHORIZED, ErrorCode.TOKEN_INVALID);

    private final MessageSource messageSource;
    private final PaginationProperties paginationProperties;

    @Value("${openapi.server-url}")
    private String serverUrl;

    @Bean
    public OpenAPI paymentOpenApi() {
        return new OpenAPI()
                .info(new Info().version("v1"))
                .servers(List.of(new Server().url(serverUrl)))
                .components(new Components().addSecuritySchemes(BEARER_AUTH,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }

    @Bean
    public OperationCustomizer headersAndErrors() {
        return (operation, handlerMethod) -> {
            Locale locale = LocaleContextHolder.getLocale();

            translateParameters(operation, locale);
            describeSizeParameter(operation);
            addHeaders(operation, locale);

            List<ErrorCode> errorCodes = new ArrayList<>();

            ApiErrorCodes apiErrorCodes = handlerMethod.getMethodAnnotation(ApiErrorCodes.class);
            if (apiErrorCodes != null) {
                errorCodes.addAll(List.of(apiErrorCodes.value()));
            }

            if (handlerMethod.hasMethodAnnotation(Idempotent.class)) {
                addIdempotencyHeader(operation, locale);
                errorCodes.addAll(IDEMPOTENCY_ERROR_CODES);
            }

            if (!handlerMethod.hasMethodAnnotation(SecurityRequirements.class)) {
                errorCodes.addAll(AUTH_ERROR_CODES);
            }

            errorCodes.add(ErrorCode.INTERNAL_ERROR);

            for (ErrorCode errorCode : errorCodes) {
                addErrorResponse(operation, errorCode, locale);
            }

            operation.setDescription(operation.getDescription() + "\n\n"
                    + message("api.errorCodes", locale) + ": " + codeList(errorCodes));

            return operation;
        };
    }

    @Bean
    public OpenApiLocaleCustomizer infoAndSchemas() {
        return (openApi, locale) -> {
            openApi.getInfo()
                    .title(message("api.info.title", locale))
                    .description(message("api.info.description", locale) + "\n\n" + errorCodeTable(locale));

            openApi.getComponents().getSecuritySchemes().get(BEARER_AUTH).setDescription(message("api.security.bearer", locale));

            Map<String, Schema> schemas = openApi.getComponents().getSchemas();

            schemas.putAll(ModelConverters.getInstance().read(ErrorResponse.class));
            for (Schema<?> schema : schemas.values()) {
                translateSchema(schema, locale);
            }

            for (Map.Entry<String, Schema> entry : schemas.entrySet()) {
                if (entry.getKey().startsWith("PagedModel")) {
                    entry.getValue().description(message("api.paged.description", locale));
                    describe(entry.getValue(), "content", message("api.paged.content", locale));
                    describe(entry.getValue(), "page", message("api.paged.page", locale));
                }
            }

            Schema<?> pageMetadata = schemas.get("PageMetadata");
            if (pageMetadata != null) {
                pageMetadata.description(message("api.paged.page", locale));
                for (Map.Entry<String, Schema> field : pageMetadata.getProperties().entrySet()) {
                    field.getValue().setDescription(message("api.pageMetadata." + field.getKey(), locale));
                }
            }
        };
    }

    private void translateSchema(Schema<?> schema, Locale locale) {
        schema.setDescription(resolve(schema.getDescription(), locale));

        if (schema.getExample() instanceof String example) {
            schema.setExample(resolve(example, locale));
        }

        if (schema.getProperties() != null) {
            for (Schema<?> property : schema.getProperties().values()) {
                translateSchema(property, locale);
            }
        }

        if (schema.getAdditionalProperties() instanceof Schema<?> valueSchema) {
            translateSchema(valueSchema, locale);
        }
    }

    private void translateParameters(Operation operation, Locale locale) {
        if (operation.getParameters() == null) {
            return;
        }

        for (Parameter parameter : operation.getParameters()) {
            String text = messageSource.getMessage("api.param." + parameter.getName(), null, null, locale);
            if (text != null) {
                parameter.setDescription(text);
            }
        }
    }

    private void describeSizeParameter(Operation operation) {
        if (operation.getParameters() == null) {
            return;
        }

        for (Parameter parameter : operation.getParameters()) {
            if ("size".equals(parameter.getName()) && "query".equals(parameter.getIn())) {
                Schema<Object> schema = parameter.getSchema();
                schema.setDefault(paginationProperties.defaultSize());
                schema.setMaximum(BigDecimal.valueOf(paginationProperties.maxSize()));
            }
        }
    }

    private void addHeaders(Operation operation, Locale locale) {
        List<String> languages = List.of(LanguageLocaleResolver.AZ.getLanguage(),
                LanguageLocaleResolver.EN.getLanguage(), LanguageLocaleResolver.RU.getLanguage());

        operation.addParametersItem(new HeaderParameter()
                .name(HttpHeaders.ACCEPT_LANGUAGE)
                .description(message("api.header.acceptLanguage", locale))
                .schema(new StringSchema()._enum(languages)));

        operation.addParametersItem(new HeaderParameter()
                .name(RequestIdFilter.REQUEST_ID_HEADER)
                .description(message("api.header.requestId", locale))
                .schema(new StringSchema().example("test-12345678")));
    }

    private void addIdempotencyHeader(Operation operation, Locale locale) {
        operation.addParametersItem(new HeaderParameter()
                .name(IdempotencyAspect.HEADER)
                .required(true)
                .description(message("api.header.idempotencyKey", locale))
                .schema(new StringSchema().example("3f2b8c1e-7d4a-4e9b-9c55-1a2b3c4d5e6f")));
    }

    private void addErrorResponse(Operation operation, ErrorCode errorCode, Locale locale) {
        String status = String.valueOf(errorCode.getStatus().value());
        String line = "`" + errorCode.getCode() + "` " + message(errorCode.getMessageKey(), locale);

        ApiResponse existing = operation.getResponses().get(status);
        if (existing != null) {
            existing.setDescription(existing.getDescription() + "\n\n" + line);
            return;
        }

        Schema<?> schema = new Schema<>().$ref("#/components/schemas/" + ErrorResponse.class.getSimpleName());

        operation.getResponses().addApiResponse(status, new ApiResponse()
                .description(line)
                .content(new Content().addMediaType(org.springframework.http.MediaType.APPLICATION_JSON_VALUE, new MediaType().schema(schema))));
    }

    private void describe(Schema<?> schema, String property, String description) {
        Schema<?> field = schema.getProperties().get(property);
        if (field != null) {
            field.setDescription(description);
        }
    }

    private String codeList(List<ErrorCode> errorCodes) {
        List<String> codes = new ArrayList<>();
        for (ErrorCode errorCode : errorCodes) {
            codes.add(errorCode.getCode());
        }
        return String.join(", ", codes);
    }

    private String message(String key, Locale locale) {
        return messageSource.getMessage(key, null, locale);
    }

    private String resolve(String keyOrText, Locale locale) {
        if (keyOrText == null) {
            return null;
        }
        return messageSource.getMessage(keyOrText, null, keyOrText, locale);
    }

    private String errorCodeTable(Locale locale) {
        StringBuilder table = new StringBuilder(message("api.info.errorTable", locale)).append("\n");

        for (ErrorCode errorCode : ErrorCode.values()) {
            table.append("| ").append(errorCode.getCode())
                    .append(" | ").append(errorCode.getStatus().value())
                    .append(" | ").append(message(errorCode.getMessageKey(), locale)).append(" |\n");
        }

        return table.toString();
    }
}
