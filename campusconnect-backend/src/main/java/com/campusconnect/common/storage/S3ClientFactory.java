package com.campusconnect.common.storage;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

import java.net.URI;
import java.time.Duration;

public final class S3ClientFactory {

    private S3ClientFactory() {}

    public static S3Client create(StorageProperties p) {
        S3ClientBuilder b = S3Client.builder()
                .region(Region.of(p.region()))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(p.accessKey(), p.secretKey())))
                .forcePathStyle(p.pathStyle())
                // Short timeouts (Phase C boundary table): a stuck storage must not hold request threads for long.
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofSeconds(10))
                        .apiCallAttemptTimeout(Duration.ofSeconds(5)).build());
        if (p.endpoint() != null && !p.endpoint().isBlank()) b.endpointOverride(URI.create(p.endpoint()));
        return b.build();
    }
}