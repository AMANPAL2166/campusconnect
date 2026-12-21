package com.campusconnect.common.storage;

import org.springframework.stereotype.Component;

/** Storage key -> public URL. The DB stores keys, never URLs, so the host/CDN can change without a data migration (Phase E). */
@Component
public class ImageUrls {

    private final String base;

    public ImageUrls(StorageProperties props) {
        String b = props.publicBaseUrl() == null ? "" : props.publicBaseUrl();
        this.base = b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    public String url(String key) {
        return (key == null || key.isBlank() || base.isBlank()) ? null : base + "/" + key;
    }
}