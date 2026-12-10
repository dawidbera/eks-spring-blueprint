package com.eksblueprint.api.service;

import com.eksblueprint.api.config.AppProperties;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/**
 * Service encapsulating AWS S3 operations (bucket check, list, put, get) against the configured bucket.
 */
@Service
public class S3StorageService {

    private final S3Client s3Client;
    private final String bucketName;

    public S3StorageService(S3Client s3Client, AppProperties properties) {
        this.s3Client = s3Client;
        this.bucketName = properties.aws().s3().bucket();
    }

    /**
     * Summary representation of a stored S3 object.
     *
     * @param key          Object key inside the bucket.
     * @param size         Object size in bytes.
     * @param lastModified Last modification timestamp.
     */
    public record S3ObjectSummary(String key, long size, Instant lastModified) {
    }

    /**
     * Verifies bucket existence and IAM permissions via a {@code HeadBucket} call.
     */
    public void verifyBucketAccess() {
        s3Client.headBucket(HeadBucketRequest.builder()
                .bucket(bucketName)
                .build());
    }

    /**
     * Lists up to 100 objects currently stored in the configured S3 bucket.
     *
     * @return List of {@link S3ObjectSummary} items.
     */
    public List<S3ObjectSummary> listObjects() {
        var response = s3Client.listObjectsV2(ListObjectsV2Request.builder()
                .bucket(bucketName)
                .maxKeys(100)
                .build());
        return response.contents().stream()
                .map(obj -> new S3ObjectSummary(
                        obj.key(),
                        obj.size() != null ? obj.size() : 0L,
                        obj.lastModified()))
                .toList();
    }

    /**
     * Uploads UTF-8 text content under the specified key.
     *
     * @param key     Target S3 object key.
     * @param content Text payload to upload.
     * @return ETag returned by S3.
     */
    public String putObject(String key, String content) {
        var response = s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucketName)
                        .key(key)
                        .contentType("text/plain; charset=utf-8")
                        .build(),
                RequestBody.fromString(content, StandardCharsets.UTF_8));
        return response.eTag();
    }

    /**
     * Reads UTF-8 text content for the given key.
     *
     * @param key Target S3 object key.
     * @return Decoded UTF-8 payload.
     */
    public String getObject(String key) {
        ResponseBytes<GetObjectResponse> bytes = s3Client.getObjectAsBytes(GetObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build());
        return bytes.asUtf8String();
    }

    public String getBucketName() {
        return bucketName;
    }
}
