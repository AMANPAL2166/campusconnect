package com.campusconnect.common.pagination;

import com.campusconnect.common.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CursorsTest {

    @Test void roundTrip() { assertThat(Cursors.decode(Cursors.encode(1022))).isEqualTo(1022); }

    @Test void encodingMatchesTheDocumentedContract() { assertThat(Cursors.encode(1022)).isEqualTo("eyJpZCI6MTAyMn0"); }

    @Test void noCursorMeansFirstPage() {
        assertThat(Cursors.decode(null)).isEqualTo(Long.MAX_VALUE);
        assertThat(Cursors.decode("  ")).isEqualTo(Long.MAX_VALUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "!!!", "e30", "eyJpZCI6LTV9", "eyJpZCI6MH0"})   // junk, {}, {"id":-5}, {"id":0}
    void tamperedCursor_isRejected(String bad) {
        assertThatThrownBy(() -> Cursors.decode(bad)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("INVALID_CURSOR"));
    }

    @Test void validJsonWithExtraFields_isRejected() {
        String c = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"id\":5,\"x\":1}".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> Cursors.decode(c)).isInstanceOf(ApiException.class);
    }

    @Test void limitBounds() {
        assertThat(Cursors.checkLimit(1)).isEqualTo(1);
        assertThat(Cursors.checkLimit(50)).isEqualTo(50);
        assertThatThrownBy(() -> Cursors.checkLimit(0)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Cursors.checkLimit(51)).isInstanceOf(ApiException.class);
    }
}