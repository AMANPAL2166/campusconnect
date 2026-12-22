package com.campusconnect.common.pagination;

import com.campusconnect.common.exception.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RankedPagingTest {

    @Test void firstWindowStartsAtZero() {
        var w = RankedPaging.window(null, 20);
        assertThat(w.offset()).isZero();
        assertThat(w.take()).isEqualTo(20);
        assertThat(w.fetchSize()).isEqualTo(21);
    }

    @Test void pageGivesOffsetCursorWhenThereIsMore() {
        var w = RankedPaging.window(null, 2);
        CursorPage<Long> p = RankedPaging.page(List.of(1L, 2L, 3L), w);
        assertThat(p.items()).containsExactly(1L, 2L);
        assertThat(p.nextCursor()).isEqualTo(Cursors.encodeOffset(2));
    }

    @Test void noNextCursorWhenRowsRunOut() {
        assertThat(RankedPaging.page(List.of(1L, 2L), RankedPaging.window(null, 2)).nextCursor()).isNull();
    }

    @Test void lastWindowIsShortened_andNothingPastTheCap() {
        var w = RankedPaging.window(Cursors.encodeOffset(40), 20);
        assertThat(w.take()).isEqualTo(10);                                     // 50 - 40
        CursorPage<Integer> p = RankedPaging.page(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), w);
        assertThat(p.items()).hasSize(10);
        assertThat(p.nextCursor()).isNull();                                    // the 11th row exists but is beyond the cap
    }

    @Test void offsetCursorsAreStrict() {
        assertThat(Cursors.decodeOffset(Cursors.encodeOffset(7))).isEqualTo(7);
        assertThat(Cursors.decodeOffset(null)).isZero();
        for (String bad : List.of("garbage", Cursors.encode(5), Cursors.encodeOffset(50), Cursors.encodeOffset(0))) {
            assertThatThrownBy(() -> Cursors.decodeOffset(bad)).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.getCode()).isEqualTo("INVALID_CURSOR"));
        }
    }

    @Test void anOffsetCursorIsNotAnIdCursor() {
        assertThatThrownBy(() -> Cursors.decode(Cursors.encodeOffset(5))).isInstanceOf(ApiException.class);
    }
}