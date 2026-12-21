package com.campusconnect.common.exception;

import com.campusconnect.common.storage.StorageException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * A SEPARATE advice on purpose: GlobalExceptionHandler extends ResponseEntityExceptionHandler, which may already
 * map some of these exceptions depending on the Spring version, and two handlers for one exception inside the SAME
 * class is a startup error. Across two advices, the higher-precedence one simply wins.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class UploadExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(UploadExceptionHandler.class);

    @ExceptionHandler(MaxUploadSizeExceededException.class)   // thrown by the multipart parser BEFORE the controller runs
    ProblemDetail tooLarge(MaxUploadSizeExceededException ex) {
        return ProblemDetails.of(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "Image must be at most 2 MB");
    }

    @ExceptionHandler(StorageException.class)
    ProblemDetail storageDown(StorageException ex) {
        ProblemDetail pd = ProblemDetails.of(HttpStatus.BAD_GATEWAY, "STORAGE_UNAVAILABLE", "Image storage is unavailable, try again");
        log.error("Object storage failure traceId={}", pd.getProperties().get("traceId"), ex);   // details in logs only
        return pd;
    }
}