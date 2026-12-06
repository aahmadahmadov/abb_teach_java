package com.spring_boot.payment_ms.client.account;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.AccountNotFoundException;
import com.spring_boot.payment_ms.exception.AccountServiceUnavailableException;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.exception.ConflictException;
import com.spring_boot.payment_ms.exception.BaseException;
import com.spring_boot.payment_ms.exception.ForbiddenException;
import com.spring_boot.payment_ms.exception.UnauthorizedException;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static org.assertj.core.api.Assertions.assertThat;

class AccountErrorDecoderTest {

    private static final String METHOD_KEY = "AccountClient#getByAccountNumber(String)";
    private static final String MESSAGE_BODY = "{\"message\":\"" + REMOTE_MESSAGE + "\"}";

    private final AccountErrorDecoder decoder = new AccountErrorDecoder();

    @Test
    void decode_badRequest_returnsBadRequestWithRemoteMessage() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.BAD_REQUEST.value(), MESSAGE_BODY));

        assertThat(result).isInstanceOf(BadRequestException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_REQUEST_REJECTED);
        assertRemoteMessage(result, REMOTE_MESSAGE);
    }

    @Test
    void decode_unauthorized_returnsUnauthorizedWithRemoteMessage() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.UNAUTHORIZED.value(), MESSAGE_BODY));

        assertThat(result).isInstanceOf(UnauthorizedException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_UNAUTHORIZED);
        assertRemoteMessage(result, REMOTE_MESSAGE);
    }

    @Test
    void decode_forbidden_returnsForbiddenWithRemoteMessage() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.FORBIDDEN.value(), MESSAGE_BODY));

        assertThat(result).isInstanceOf(ForbiddenException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_FORBIDDEN);
        assertRemoteMessage(result, REMOTE_MESSAGE);
    }

    @Test
    void decode_notFound_returnsAccountNotFoundWithRemoteMessage() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.NOT_FOUND.value(), MESSAGE_BODY));

        assertThat(result).isInstanceOf(AccountNotFoundException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_NOT_FOUND);
        assertRemoteMessage(result, REMOTE_MESSAGE);
    }

    @Test
    void decode_internalServerError_returnsServiceUnavailableWithRemoteMessage() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.INTERNAL_SERVER_ERROR.value(), MESSAGE_BODY));

        assertThat(result).isInstanceOf(AccountServiceUnavailableException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_SERVICE_ERROR);
        assertRemoteMessage(result, REMOTE_MESSAGE);
    }

    @Test
    void decode_serviceUnavailable_returnsServiceUnavailable() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.SERVICE_UNAVAILABLE.value(), null));

        assertThat(result).isInstanceOf(AccountServiceUnavailableException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_SERVICE_ERROR);
    }

    @Test
    void decode_conflict_returnsConflictWithRemoteMessage() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.CONFLICT.value(), MESSAGE_BODY));

        assertThat(result).isInstanceOf(ConflictException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_CONFLICT);
        assertRemoteMessage(result, REMOTE_MESSAGE);
    }

    @Test
    void decode_otherClientError_returnsServiceUnavailableWithRemoteMessage() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.UNPROCESSABLE_CONTENT.value(), MESSAGE_BODY));

        assertThat(result).isInstanceOf(AccountServiceUnavailableException.class);
        assertErrorCode(result, ErrorCode.ACCOUNT_SERVICE_ERROR);
        assertRemoteMessage(result, REMOTE_MESSAGE);
    }

    @Test
    void decode_redirect_returnsDefaultFeignException() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.FOUND.value(), null));

        assertThat(result).isInstanceOf(FeignException.class).isNotInstanceOf(BaseException.class);
    }

    @Test
    void decode_unknownStatus_returnsDefaultFeignException() {
        Exception result = decoder.decode(METHOD_KEY, response(599, null));

        assertThat(result).isInstanceOf(FeignException.class).isNotInstanceOf(BaseException.class);
    }

    @Test
    void decode_emptyBody_remoteMessageIsNull() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.NOT_FOUND.value(), null));

        assertThat(result).isInstanceOf(AccountNotFoundException.class);
        assertRemoteMessage(result, null);
    }

    @Test
    void decode_bodyNotJson_remoteMessageIsNull() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.NOT_FOUND.value(), "<html>" + REMOTE_MESSAGE + "</html>"));

        assertThat(result).isInstanceOf(AccountNotFoundException.class);
        assertRemoteMessage(result, null);
    }

    @Test
    void decode_blankMessage_remoteMessageIsNull() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.FORBIDDEN.value(), "{\"message\":\"  \"}"));

        assertRemoteMessage(result, null);
    }

    @Test
    void decode_messageNotText_remoteMessageIsNull() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.UNAUTHORIZED.value(), "{\"message\":123}"));

        assertRemoteMessage(result, null);
    }

    @Test
    void decode_noMessageField_remoteMessageIsNull() {
        Exception result = decoder.decode(METHOD_KEY, response(HttpStatus.UNAUTHORIZED.value(), "{\"status\":401}"));

        assertRemoteMessage(result, null);
    }

    private Response response(int status, String body) {
        Request request = Request.create(Request.HttpMethod.GET, "http://account-ms/api/accounts/by-number/" + ACCOUNT_NUMBER, Map.of(), null, StandardCharsets.UTF_8, null);

        Response.Builder builder = Response.builder()
                .status(status)
                .reason("reason")
                .request(request)
                .headers(Map.of());

        if (body != null) {
            builder.body(body, StandardCharsets.UTF_8);
        }

        return builder.build();
    }

    private void assertErrorCode(Exception result, ErrorCode errorCode) {
        assertThat(((BaseException) result).getErrorCode()).isEqualTo(errorCode);
    }

    private void assertRemoteMessage(Exception result, String message) {
        assertThat(((BaseException) result).getRemoteMessage()).isEqualTo(message);
    }
}
