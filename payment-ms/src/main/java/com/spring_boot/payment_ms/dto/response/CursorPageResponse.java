package com.spring_boot.payment_ms.dto.response;

import com.spring_boot.payment_ms.pagination.CursorCodec;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.function.Function;

@Schema(description = "api.schema.cursorPageResponse")
public record CursorPageResponse<T>(

        @Schema(description = "api.schema.cursorPageResponse.content")
        List<T> content,

        @Schema(description = "api.schema.cursorPageResponse.nextCursor", example = "MTQ")
        String nextCursor,

        @Schema(description = "api.schema.cursorPageResponse.hasNext", example = "true")
        boolean hasNext
) {

    public static <E, T> CursorPageResponse<T> of(List<E> rows, int pageSize, Function<E, Long> idOf, Function<E, T> mapper) {
        boolean hasNext = rows.size() > pageSize;

        List<E> pageRows = rows;
        if (hasNext) {
            pageRows = rows.subList(0, pageSize);
        }

        String nextCursor = null;
        if (hasNext) {
            nextCursor = CursorCodec.encode(idOf.apply(pageRows.get(pageRows.size() - 1)));
        }

        List<T> content = pageRows.stream().map(mapper).toList();

        return new CursorPageResponse<>(content, nextCursor, hasNext);
    }
}
