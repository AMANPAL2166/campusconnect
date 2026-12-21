
package com.campusconnect.common.storage;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class InMemoryFileStorage implements FileStorage {

    private static final int PAGE_SIZE = 1000;

    private final ConcurrentMap<String, StoredFile> files =
            new ConcurrentHashMap<>();

    private volatile boolean failPuts;

    @Override
    public void put(String key, byte[] bytes, String contentType) {

        if (failPuts) {
            throw new StorageException(
                    "Simulated storage failure",
                    new IllegalStateException(
                            "In-memory storage configured to fail"
                    )
            );
        }

        if (key == null || bytes == null || contentType == null) {
            throw new IllegalArgumentException(
                    "Key, bytes and contentType must not be null"
            );
        }

        files.put(
                key,
                new StoredFile(
                        bytes.clone(),
                        contentType,
                        Instant.now()
                )
        );
    }

    @Override
    public void deleteQuietly(String key) {
        if (key != null) {
            files.remove(key);
        }
    }

    @Override
    public void forEachPage(
            String prefix,
            Consumer<List<StoredObject>> consumer
    ) {

        List<StoredObject> objects = files.entrySet()
                .stream()
                .filter(entry -> entry.getKey().startsWith(prefix))
                .map(entry -> new StoredObject(
                        entry.getKey(),
                        entry.getValue().lastModified()
                ))
                .sorted(Comparator.comparing(StoredObject::key))
                .toList();

        for (int start = 0; start < objects.size(); start += PAGE_SIZE) {
            int end = Math.min(start + PAGE_SIZE, objects.size());

            consumer.accept(
                    new ArrayList<>(objects.subList(start, end))
            );
        }
    }

    public boolean exists(String key) {
        return files.containsKey(key);
    }

    public StoredFile get(String key) {
        StoredFile file = files.get(key);

        if (file == null) {
            return null;
        }

        return new StoredFile(
                file.bytes().clone(),
                file.contentType(),
                file.lastModified()
        );
    }

    public Set<String> keys() {
        return files.keySet()
                .stream()
                .collect(Collectors.toUnmodifiableSet());
    }

    public void backdate(String key, Instant time) {
        files.computeIfPresent(
                key,
                (k, file) -> new StoredFile(
                        file.bytes(),
                        file.contentType(),
                        time
                )
        );
    }

    public void failPuts(boolean fail) {
        this.failPuts = fail;
    }

    // Must be declared exactly once.
    public record StoredFile(
            byte[] bytes,
            String contentType,
            Instant lastModified
    ) {}

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        InMemoryFileStorage inMemoryFileStorage() {
            return new InMemoryFileStorage();
        }
    }
}
