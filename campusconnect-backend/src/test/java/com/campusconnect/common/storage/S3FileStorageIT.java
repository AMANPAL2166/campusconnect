package com.campusconnect.common.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Proves the REAL S3 behaviour (put, headers, delete, list, failure translation) against MinIO. */
@Testcontainers
class S3FileStorageIT {

    @Container
    static final MinIOContainer MINIO = new MinIOContainer(DockerImageName.parse("minio/minio:latest"));

    private static final String BUCKET = "it-bucket";
    private S3Client client;
    private S3FileStorage storage;

    private static StorageProperties props(String endpoint, String user, String pass) {
        return new StorageProperties(endpoint, "us-east-1", BUCKET, user, pass, "", true, 24, 10, 2_097_152L);
    }

    @BeforeEach
    void setUp() {
        StorageProperties p = props(MINIO.getS3URL(), MINIO.getUserName(), MINIO.getPassword());
        client = S3ClientFactory.create(p);               // the SAME factory production uses
        try { client.createBucket(b -> b.bucket(BUCKET)); } catch (BucketAlreadyOwnedByYouException ignored) { }
        storage = new S3FileStorage(client, p);
    }

    private String key(String prefix) { return prefix + "/" + UUID.randomUUID() + ".png"; }

    @Test
    void put_storesBytes_contentType_andLongImmutableCacheHeader() {
        String k = key("it-posts");
        storage.put(k, new byte[]{1, 2, 3}, "image/png");

        var got = client.getObjectAsBytes(b -> b.bucket(BUCKET).key(k));
        assertThat(got.asByteArray()).containsExactly(1, 2, 3);
        assertThat(got.response().contentType()).isEqualTo("image/png");
        assertThat(got.response().cacheControl()).contains("immutable");
    }

    @Test
    void deleteQuietly_removesTheObject_andIsHarmlessForMissingKeys() {
        String k = key("it-posts");
        storage.put(k, new byte[]{1}, "image/png");
        storage.deleteQuietly(k);
        assertThatThrownBy(() -> client.headObject(b -> b.bucket(BUCKET).key(k))).isInstanceOf(S3Exception.class);
        assertThatCode(() -> storage.deleteQuietly(k)).doesNotThrowAnyException();
        assertThatCode(() -> storage.deleteQuietly(key("it-never"))).doesNotThrowAnyException();
    }

    @Test
    void forEachPage_listsOnlyThePrefix_withLastModified() {
        String a = key("it-list"), b = key("it-list"), other = key("it-other");
        storage.put(a, new byte[]{1}, "image/png");
        storage.put(b, new byte[]{1}, "image/png");
        storage.put(other, new byte[]{1}, "image/png");

        List<StoredObject> seen = new ArrayList<>();
        storage.forEachPage("it-list/", seen::addAll);

        assertThat(seen).extracting(StoredObject::key).containsExactlyInAnyOrder(a, b);
        assertThat(seen).allSatisfy(o -> assertThat(o.lastModified()).isAfter(Instant.now().minus(10, ChronoUnit.MINUTES)));
    }

    @Test
    void unreachableStorage_putFailsAsStorageException_deleteStaysQuiet() {
        StorageProperties dead = props("http://localhost:1", "x", "y");
        S3FileStorage broken = new S3FileStorage(S3ClientFactory.create(dead), dead);
        assertThatThrownBy(() -> broken.put("posts/x.png", new byte[]{1}, "image/png")).isInstanceOf(StorageException.class);
        assertThatCode(() -> broken.deleteQuietly("posts/x.png")).doesNotThrowAnyException();
    }
}