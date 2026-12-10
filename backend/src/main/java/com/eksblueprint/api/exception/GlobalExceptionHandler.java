package com.eksblueprint.api.exception;

import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.time.Instant;
import java.util.Map;

/**
 * Translates S3 SDK and validation exceptions into structured JSON HTTP responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NoSuchKeyException.class)
    public ResponseEntity<Map<String, Object>> handleNoSuchKey(NoSuchKeyException ex) {
        return buildError(HttpStatus.NOT_FOUND, "S3 object not found", ex.getMessage());
    }

    @ExceptionHandler(SdkException.class)
    public ResponseEntity<Map<String, Object>> handleAwsSdkError(SdkException ex) {
        return buildError(HttpStatus.BAD_GATEWAY, "AWS S3 request failed", ex.getMessage());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(ConstraintViolationException ex) {
        return buildError(HttpStatus.BAD_REQUEST, "Validation failed", ex.getMessage());
    }

    private static ResponseEntity<Map<String, Object>> buildError(
            HttpStatus status, String error, String detail) {
        return ResponseEntity.status(status).body(Map.of(
                "timestamp", Instant.now().toString(),
                "status", status.value(),
                "error", error,
                "detail", detail != null ? detail : ""
        ));
    }
}
