package com.spring_boot.payment_ms.client.account;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.AccountNotFoundException;
import com.spring_boot.payment_ms.exception.AccountServiceUnavailableException;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.exception.ConflictException;
import com.spring_boot.payment_ms.exception.ForbiddenException;
import com.spring_boot.payment_ms.exception.UnauthorizedException;
import feign.Response;
import feign.codec.ErrorDecoder;
import org.springframework.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;

public class AccountErrorDecoder implements ErrorDecoder {

    private final JsonMapper jsonMapper = new JsonMapper();
    private final ErrorDecoder defaultDecoder = new ErrorDecoder.Default();

    @Override
    public Exception decode(String methodKey, Response response) {
        HttpStatus status = HttpStatus.resolve(response.status());

        if (status == null) {
            return defaultDecoder.decode(methodKey, response);
        }

        if (status.is5xxServerError()) {
            return new AccountServiceUnavailableException(readMessage(response));
        }

        if (!status.is4xxClientError()) {
            return defaultDecoder.decode(methodKey, response);
        }

        return switch (status) {
            case BAD_REQUEST -> new BadRequestException(ErrorCode.ACCOUNT_REQUEST_REJECTED, readMessage(response));
            case UNAUTHORIZED -> new UnauthorizedException(ErrorCode.ACCOUNT_UNAUTHORIZED, readMessage(response));
            case FORBIDDEN -> new ForbiddenException(ErrorCode.ACCOUNT_FORBIDDEN, readMessage(response));
            case NOT_FOUND -> new AccountNotFoundException(readMessage(response));
            case CONFLICT -> new ConflictException(ErrorCode.ACCOUNT_CONFLICT, readMessage(response));
            default -> new AccountServiceUnavailableException(readMessage(response));
        };
    }

    private String readMessage(Response response) {
        if (response.body() == null) {
            return null;
        }

        try (InputStream body = response.body().asInputStream()) {
            JsonNode message = jsonMapper.readTree(body).path("message");

            if (message.isString() && !message.asString().isBlank()) {
                return message.asString();
            }
        } catch (IOException | JacksonException e) {
            return null;
        }

        return null;
    }
}
