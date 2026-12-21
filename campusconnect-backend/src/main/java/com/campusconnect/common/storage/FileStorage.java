package com.campusconnect.common.storage;

import java.util.List;
import java.util.function.Consumer;

/** The only thing the app knows about storage. S3/MinIO today, anything else tomorrow. */
public interface FileStorage {

    /** Throws StorageException if the object could not be stored. */
    void put(String key, byte[] bytes, String contentType);

    /** Never throws: a failed delete leaves an orphan, and the cleanup job removes it later. */
    void deleteQuietly(String key);

    /** Calls the consumer once per page (up to 1000 objects) of keys starting with prefix. */
    void forEachPage(String prefix, Consumer<List<StoredObject>> consumer);
}