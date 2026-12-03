package com.campusconnect.common.pagination;

import com.campusconnect.common.exception.ApiException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Opaque cursor = Base64URL of {"id":123}. The client never builds or parses it. */
public final class Cursors {

    public static final int MAX_LIMIT = 50;
    private static final Pattern JSON = Pattern.compile("^\\{\"id\":(\\d{1,18})}$");   // strict on purpose

    private Cursors() {}

    public static String encode(long id) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("{\"id\":" + id + "}").getBytes(StandardCharsets.UTF_8));
    }

    /** No cursor = first page = "older than the biggest possible id". One query shape for every page. */
    public static long decode(String cursor) {
        if (cursor == null || cursor.isBlank()) return Long.MAX_VALUE;
        try {
            Matcher m = JSON.matcher(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
            if (m.matches()) {
                long id = Long.parseLong(m.group(1));
                if (id > 0) return id;
            }
        } catch (IllegalArgumentException ignored) {   // bad Base64 or number: fall through to 400
        }
        throw ApiException.badRequest("INVALID_CURSOR", "Invalid cursor");
    }

    /** Explicit contract (Phase F): out-of-range is a 400, not silently clamped. */
    public static int checkLimit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw ApiException.badRequest("VALIDATION_FAILED", "limit must be between 1 and " + MAX_LIMIT);
        }
        return limit;
    }
}