
package com.campusconnect.common.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.dao.QueryTimeoutException;
import java.util.List;
import java.util.Map;

/**
 * Centralized exception handler.
 * Preserves Spring's default HTTP error handling.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ProblemDetail handleApi(ApiException ex) {

        ProblemDetail pd = ProblemDetails.of(
                ex.getStatus(),
                ex.getCode(),
                ex.getMessage()
        );

        ex.getProperties().forEach(pd::setProperty);

        return pd;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {

        ProblemDetail pd = ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed"
        );

        List<Map<String, String>> errors =
                ex.getBindingResult()
                        .getFieldErrors()
                        .stream()
                        .map(f -> Map.of(
                                "field", f.getField(),
                                "message", f.getDefaultMessage() == null
                                        ? "invalid"
                                        : f.getDefaultMessage()
                        ))
                        .toList();

        pd.setProperty("errors", errors);

        return handleExceptionInternal(
                ex,
                pd,
                headers,
                HttpStatus.BAD_REQUEST,
                request
        );
    }

    /**
     * Backstop for unhandled database constraint violations.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleIntegrity(DataIntegrityViolationException ex) {

        log.warn("Unhandled constraint violation", ex);

        return ProblemDetails.of(
                HttpStatus.CONFLICT,
                "DATA_CONFLICT",
                "Request conflicts with existing data"
        );
    }

    /**
     * Let Spring Security handle 401/403 responses.
     */
    @ExceptionHandler({
            AccessDeniedException.class,
            AuthenticationException.class
    })
    void rethrowSecurity(Exception ex) throws Exception {
        throw ex;
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {

        ProblemDetail pd = ProblemDetails.of(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "Something went wrong"
        );

        log.error(
                "Unexpected error traceId={}",
                pd.getProperties().get("traceId"),
                ex
        );

        return pd;
    }

    @ExceptionHandler(RateLimitedException.class)
    ResponseEntity<ProblemDetail> handleRateLimited(
            RateLimitedException ex) {

        return ResponseEntity
                .status(HttpStatus.TOO_MANY_REQUESTS)
                .header(
                        HttpHeaders.RETRY_AFTER,
                        String.valueOf(ex.getRetryAfterSeconds())
                )
                .body(
                        ProblemDetails.of(
                                HttpStatus.TOO_MANY_REQUESTS,
                                "RATE_LIMITED",
                                ex.getMessage()
                        )
                );
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {

        ProblemDetail pd = ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "MALFORMED_REQUEST",
                "Request body is missing or malformed"
        );

        return handleExceptionInternal(
                ex,
                pd,
                headers,
                HttpStatus.BAD_REQUEST,
                request
        );
    }
    @ExceptionHandler(QueryTimeoutException.class)
    ProblemDetail handleQueryTimeout(QueryTimeoutException ex) {
        ProblemDetail pd = ProblemDetails.of(HttpStatus.SERVICE_UNAVAILABLE, "QUERY_TIMEOUT",
                "That took too long. Try more specific words or filters.");
        log.warn("Query timeout traceId={}", pd.getProperties().get("traceId"));
        return pd;
    }
}
