package com.spring_boot.payment_ms.pagination;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static com.spring_boot.payment_ms.TestData.PAYMENT_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CursorCodecTest {

    @Test
    void encode_id_returnsUrlSafeBase64WithoutPadding() {
        String cursor = CursorCodec.encode(PAYMENT_ID);

        assertThat(cursor).isEqualTo(Base64.getUrlEncoder().withoutPadding().encodeToString(String.valueOf(PAYMENT_ID).getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void decode_encodedId_returnsSameId() {
        Long id = CursorCodec.decode(CursorCodec.encode(PAYMENT_ID));

        assertThat(id).isEqualTo(PAYMENT_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not base64!", "YWJj", "MA", "LTU"})
    void decode_invalidCursor_throwsBadRequest(String cursor) {
        assertThatThrownBy(() -> CursorCodec.decode(cursor))
                .isInstanceOf(BadRequestException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_CURSOR);
    }
}
