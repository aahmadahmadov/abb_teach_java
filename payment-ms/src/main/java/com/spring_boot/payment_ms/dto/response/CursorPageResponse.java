package com.spring_boot.payment_ms.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "api.schema.cursorPage")
public record CursorPageResponse<T>(

        @Schema(description = "api.schema.cursorPage.content")
        List<T> content,

        @Schema(description = "api.schema.cursorPage.nextCursor", example = "MTQ")
        String nextCursor,

        @Schema(description = "api.schema.cursorPage.hasNext", example = "true")
        boolean hasNext
) {
}
