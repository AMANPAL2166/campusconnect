package com.campusconnect.common.exception;

import org.springframework.http.HttpStatus;
import java.util.LinkedHashMap;
import java.util.Map;

/** Base for all expected, client-facing errors. Services throw these. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
    private final Map<String, Object> properties = new LinkedHashMap<>();

    /** Extra fields for the error body, e.g. currentStatus. Chainable. */
    public ApiException with(String key, Object value) {
        properties.put(key, value);
        return this;
    }

    public Map<String, Object> getProperties() { return properties; }

    public HttpStatus getStatus() { return status; }
    public String getCode() { return code; }

    public static ApiException badRequest(String code, String msg)   { return new ApiException(HttpStatus.BAD_REQUEST, code, msg); }
    public static ApiException unauthorized(String code, String msg) { return new ApiException(HttpStatus.UNAUTHORIZED, code, msg); }
    public static ApiException forbidden(String code, String msg)    { return new ApiException(HttpStatus.FORBIDDEN, code, msg); }
    public static ApiException notFound(String code, String msg)     { return new ApiException(HttpStatus.NOT_FOUND, code, msg); }
    public static ApiException conflict(String code, String msg)     { return new ApiException(HttpStatus.CONFLICT, code, msg); }
    public static ApiException payloadTooLarge(String code, String msg)       { return new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, code, msg); }
    public static ApiException unsupportedMediaType(String code, String msg)  { return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, code, msg); }
}