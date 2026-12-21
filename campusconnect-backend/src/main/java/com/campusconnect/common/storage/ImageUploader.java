package com.campusconnect.common.storage;

import com.campusconnect.common.exception.ApiException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

/** Validate + sanitize + store. Returns the storage KEY (never a URL). Must be called OUTSIDE a DB transaction (Phase D, D3). */
@Component
public class ImageUploader {

    private final ImageSanitizer sanitizer;
    private final FileStorage storage;
    private final long maxBytes;

    public ImageUploader(ImageSanitizer sanitizer, FileStorage storage, StorageProperties props) {
        this.sanitizer = sanitizer; this.storage = storage; this.maxBytes = props.maxImageBytes();
    }

    /** @param prefix e.g. "posts" or "avatars". The key is random: nothing from the client reaches it. */
    public String upload(MultipartFile file, String prefix, int maxSide) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("INVALID_IMAGE", "Image file is missing or empty");
        if (file.getSize() > maxBytes) {                     // also enforced by the multipart parser; this makes it testable
            throw ApiException.payloadTooLarge("PAYLOAD_TOO_LARGE", "Image must be at most 2 MB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();                         // <= 2 MB
        } catch (IOException e) {
            throw ApiException.badRequest("INVALID_IMAGE", "The file could not be read");
        }
        ImageSanitizer.ProcessedImage img = sanitizer.process(bytes, maxSide);
        String key = prefix + "/" + UUID.randomUUID() + "." + img.extension();
        storage.put(key, img.bytes(), img.contentType());
        return key;
    }

    public void discardQuietly(String key) {
        if (key != null) storage.deleteQuietly(key);
    }
}