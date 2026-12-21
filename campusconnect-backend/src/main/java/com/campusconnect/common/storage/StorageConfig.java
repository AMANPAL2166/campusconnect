package com.campusconnect.common.storage;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
class StorageConfig {
    @Bean S3Client s3Client(StorageProperties props) { return S3ClientFactory.create(props); }   // closed on shutdown
}