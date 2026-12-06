package com.spring_boot.payment_ms.config;

import com.spring_boot.payment_ms.dto.response.ErrorResponse;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.logging.RequestIdFilter;
import io.swagger.v3.core.converter.ModelConverters;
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

@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";

    private final MessageSource messageSource;
    private final String serverUrl;
    private final PaginationProperties paginationProperties;

    public OpenApiConfig(MessageSource messageSource, @Value("${openapi.server-url}") String serverUrl, PaginationProperties paginationProperties) {
        this.messageSource = messageSource;
        this.serverUrl = serverUrl;
        this.paginationProperties = paginationProperties;
    }

    @Bean
    public OpenAPI paymentOpenApi() {
        return new OpenAPI()
                .servers(List.of(new Server().url(serverUrl)))
                .components(new Components().addSecuritySchemes(BEARER_AUTH,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }

    @Bean
    public OperationCustomizer errorCodeResponses() {
        return (operation, handlerMethod) -> {
            ApiErrorCodes errorCodes = handlerMethod.getMethodAnnotation(ApiErrorCodes.class);

            if (errorCodes == null) {
                return operation;
            }

            Locale locale = LocaleContextHolder.getLocale();
            List<String> codes = new ArrayList<>();

            for (ErrorCode errorCode : errorCodes.value()) {
                addErrorResponse(operation, errorCode, locale);
                codes.add(errorCode.getCode());
            }

            operation.setDescription(operation.getDescription() + "\n\n"
                    + message("api.errors.title", locale) + ": " + String.join(", ", codes));

            return operation;
        };
    }

    @Bean
    public OpenApiLocaleCustomizer localizedTexts() {
        return (openApi, locale) -> {
            openApi.info(new Info()
                    .title(message("api.info.title", locale))
                    .version("v1")
                    .description(message("api.info.description", locale) + "\n\n" + errorCodeTable(locale)));

            openApi.getComponents().getSecuritySchemes().get(BEARER_AUTH).setDescription(message("api.security.bearer", locale));

            ModelConverters.getInstance().read(ErrorResponse.class).forEach(openApi.getComponents()::addSchemas);
            openApi.getComponents().getSchemas().values().forEach(schema -> resolveSchemaTexts(schema, locale));

            openApi.getPaths().values().forEach(pathItem -> pathItem.readOperations().forEach(operation -> {
                describeSizeParameter(operation);
                addGlobalHeaders(operation, locale);
            }));
        };
    }

    private void addErrorResponse(Operation operation, ErrorCode errorCode, Locale locale) {
        String status = String.valueOf(errorCode.getStatus().value());
        String line = "- " + errorCode.getCode() + ": " + message(errorCode.getMessageKey(), locale);
        ApiResponse response = operation.getResponses().get(status);

        if (response == null) {
            operation.getResponses().addApiResponse(status, new ApiResponse().description(line).content(errorContent()));
        } else {
            response.setDescription(response.getDescription() + "\n" + line);
        }
    }

    private Content errorContent() {
        Schema<?> schema = new Schema<>().$ref("#/components/schemas/ErrorResponse");
        return new Content().addMediaType(org.springframework.http.MediaType.APPLICATION_JSON_VALUE, new MediaType().schema(schema));
    }

    private void resolveSchemaTexts(Schema<?> schema, Locale locale) {
        schema.setDescription(resolve(schema.getDescription(), locale));

        if (schema.getProperties() == null) {
            return;
        }

        for (Schema<?> property : schema.getProperties().values()) {
            property.setDescription(resolve(property.getDescription(), locale));

            if (property.getExample() instanceof String example) {
                property.setExample(resolve(example, locale));
            }

            if (property.getAdditionalProperties() instanceof Schema<?> valueSchema) {
                valueSchema.setDescription(resolve(valueSchema.getDescription(), locale));

                if (valueSchema.getExample() instanceof String example) {
                    valueSchema.setExample(resolve(example, locale));
                }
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

    private void addGlobalHeaders(Operation operation, Locale locale) {
        operation.addParametersItem(new HeaderParameter()
                .name(HttpHeaders.ACCEPT_LANGUAGE)
                .description(message("api.header.acceptLanguage", locale))
                .schema(new StringSchema()._enum(List.of("az", "en", "ru"))));

        operation.addParametersItem(new HeaderParameter()
                .name(RequestIdFilter.REQUEST_ID_HEADER)
                .description(message("api.header.requestId", locale))
                .schema(new StringSchema().example("test-req-0001")));
    }

    private String errorCodeTable(Locale locale) {
        StringBuilder table = new StringBuilder("### " + message("api.errors.title", locale) + "\n\n")
                .append("| ").append(message("api.errors.code", locale))
                .append(" | ").append(message("api.errors.status", locale))
                .append(" | ").append(message("api.errors.message", locale)).append(" |\n")
                .append("|---|---|---|\n");

        for (ErrorCode errorCode : ErrorCode.values()) {
            table.append("| ").append(errorCode.getCode())
                    .append(" | ").append(errorCode.getStatus().value())
                    .append(" | ").append(message(errorCode.getMessageKey(), locale)).append(" |\n");
        }

        return table.toString();
    }

    private String message(String key, Locale locale) {
        return messageSource.getMessage(key, null, locale);
    }

    private String resolve(String text, Locale locale) {
        if (text == null) {
            return null;
        }
        return messageSource.getMessage(text, null, text, locale);
    }
}
