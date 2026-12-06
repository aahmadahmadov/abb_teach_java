package com.spring_boot.payment_ms.dto.response;

import com.spring_boot.payment_ms.pagination.CursorCodec;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class CursorPageResponseTest {

    private static final int PAGE_SIZE = 2;

    @Test
    void of_noRows_returnsEmptyLastPage() {
        CursorPageResponse<String> result = CursorPageResponse.of(List.<Long>of(), PAGE_SIZE, Function.identity(), String::valueOf);

        assertThat(result.content()).isEmpty();
        assertThat(result.hasNext()).isFalse();
        assertThat(result.nextCursor()).isNull();
    }

    @Test
    void of_exactlyPageSize_returnsLastPage() {
        CursorPageResponse<String> result = CursorPageResponse.of(List.of(14L, 8L), PAGE_SIZE, Function.identity(), String::valueOf);

        assertThat(result.content()).containsExactly("14", "8");
        assertThat(result.hasNext()).isFalse();
        assertThat(result.nextCursor()).isNull();
    }

    @Test
    void of_onePastPageSize_trimsAndPointsToLastKeptRow() {
        CursorPageResponse<String> result = CursorPageResponse.of(List.of(14L, 8L, 2L), PAGE_SIZE, Function.identity(), String::valueOf);

        assertThat(result.content()).containsExactly("14", "8");
        assertThat(result.hasNext()).isTrue();
        assertThat(result.nextCursor()).isEqualTo(CursorCodec.encode(8L));
    }
}
