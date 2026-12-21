package com.campusconnect.common.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.List;
import java.util.function.Consumer;

@Component
public class S3FileStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(S3FileStorage.class);
    private final S3Client s3;
    private final String bucket;

    public S3FileStorage(S3Client s3, StorageProperties props) { this.s3 = s3; this.bucket = props.bucket(); }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        try {
            s3.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType)
                            // The key is a fresh UUID and the bytes never change, so browsers/CDNs may cache for a year.
                            .cacheControl("public, max-age=31536000, immutable").build(),
                    RequestBody.fromBytes(bytes));
        } catch (SdkException e) {
            throw new StorageException("Could not store object", e);
        }
    }

    @Override
    public void deleteQuietly(String key) {
        try {
            s3.deleteObject(b -> b.bucket(bucket).key(key));       // S3 delete is idempotent: a missing key is fine
        } catch (RuntimeException e) {
            log.warn("Could not delete a stored object: {}", e.getClass().getSimpleName());
        }
    }

    @Override
    public void forEachPage(String prefix, Consumer<List<StoredObject>> consumer) {
        try {
            for (ListObjectsV2Response page : s3.listObjectsV2Paginator(b -> b.bucket(bucket).prefix(prefix))) {
                consumer.accept(page.contents().stream().map(o -> new StoredObject(o.key(), o.lastModified())).toList());
            }
        } catch (SdkException e) {
            throw new StorageException("Could not list objects", e);
        }
    }
}