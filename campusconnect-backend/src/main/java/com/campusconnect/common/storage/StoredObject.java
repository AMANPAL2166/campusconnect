package com.campusconnect.common.storage;

import java.time.Instant;

public record StoredObject(String key, Instant lastModified) {}