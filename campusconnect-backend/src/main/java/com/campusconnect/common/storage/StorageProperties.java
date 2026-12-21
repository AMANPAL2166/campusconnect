package com.campusconnect.common.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(String endpoint, String region, String bucket, String accessKey, String secretKey,
                                String publicBaseUrl, boolean pathStyle, long orphanGraceHours,
                                int avatarUploadsPerHour, long maxImageBytes) {}