package com.campusconnect.common.pagination;

import java.util.List;

/**
 * Paging for RELEVANCE-ranked lists (Phase E, E5). Order depends on a score, not on id, so an id cursor cannot work.
 * We return only the top MAX_RESULTS and page through them with a small offset. Cost is bounded by the cap.
 */
public final class RankedPaging {

    public static final int MAX_RESULTS = 50;

    private RankedPaging() {}

    /** take = rows to RETURN. fetchSize = take + 1: the extra row only answers "is there a next page?". */
    public record Window(int offset, int take) {
        public int fetchSize() { return take + 1; }
    }

    public static Window window(String cursor, int limit) {
        int offset = Cursors.decodeOffset(cursor);
        return new Window(offset, Math.min(limit, MAX_RESULTS - offset));
    }

    public static <T> CursorPage<T> page(List<T> fetched, Window w) {
        boolean extra = fetched.size() > w.take();
        List<T> items = extra ? fetched.subList(0, w.take()) : fetched;
        boolean more = extra && w.offset() + w.take() < MAX_RESULTS;      // nothing past the cap
        return new CursorPage<>(items, more ? Cursors.encodeOffset(w.offset() + w.take()) : null);
    }
}