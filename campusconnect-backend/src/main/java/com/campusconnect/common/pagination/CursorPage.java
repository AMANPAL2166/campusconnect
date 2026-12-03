package com.campusconnect.common.pagination;

import java.util.List;

/** Standard list envelope (Phase F). nextCursor == null means "last page". */
public record CursorPage<T>(List<T> items, String nextCursor) {}