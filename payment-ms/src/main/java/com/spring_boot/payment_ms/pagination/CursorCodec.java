package com.spring_boot.payment_ms.pagination;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.exception.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class CursorCodec {

    private CursorCodec() {
    }

    public static String encode(Long id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(String.valueOf(id).getBytes(StandardCharsets.UTF_8));
    }

    public static Long decode(String cursor) {
        Long id;

        try {
            id = Long.valueOf(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(ErrorCode.INVALID_CURSOR);
        }

        if (id <= 0) {
            throw new BadRequestException(ErrorCode.INVALID_CURSOR);
        }

        return id;
    }
}
