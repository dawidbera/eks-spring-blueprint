package com.eksblueprint.api.controller;

import com.eksblueprint.api.service.S3StorageService;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * REST controller verifying direct Pod-to-S3 connectivity using IRSA or local S3 endpoints.
 */
@RestController
@RequestMapping("/api/v1/s3")
@Validated
public class S3Controller {

    private final S3StorageService storageService;

    public S3Controller(S3StorageService storageService) {
        this.storageService = storageService;
    }

    /**
     * Checks whether the Pod can reach and access the configured S3 bucket.
     *
     * @return Connectivity status and target bucket name.
     */
    @GetMapping("/health")
    public Map<String, Object> s3Health() {
        storageService.verifyBucketAccess();
        return Map.of(
                "status", "UP",
                "bucket", storageService.getBucketName()
        );
    }

    /**
     * Lists objects in the configured S3 bucket.
     *
     * @return Bucket name and object summaries.
     */
    @GetMapping("/objects")
    public Map<String, Object> listObjects() {
        List<S3StorageService.S3ObjectSummary> objects = storageService.listObjects();
        return Map.of(
                "bucket", storageService.getBucketName(),
                "count", objects.size(),
                "objects", objects
        );
    }

    /**
     * Uploads a text object to the configured S3 bucket.
     *
     * @param key     Object key.
     * @param payload Plain-text object body.
     * @return Upload confirmation including bucket, key, and ETag.
     */
    @PutMapping("/objects/{key}")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> putObject(
            @PathVariable @NotBlank String key,
            @RequestBody @NotBlank String payload) {
        String etag = storageService.putObject(key, payload);
        return Map.of(
                "bucket", storageService.getBucketName(),
                "key", key,
                "etag", etag != null ? etag : ""
        );
    }

    /**
     * Retrieves a text object from the configured S3 bucket.
     *
     * @param key Object key.
     * @return Object content and metadata.
     */
    @GetMapping("/objects/{key}")
    public Map<String, Object> getObject(@PathVariable @NotBlank String key) {
        String content = storageService.getObject(key);
        return Map.of(
                "bucket", storageService.getBucketName(),
                "key", key,
                "content", content
        );
    }
}
