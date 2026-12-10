package com.eksblueprint.api;

import com.eksblueprint.api.config.AppProperties;
import com.eksblueprint.api.service.S3StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class S3StorageServiceTest {

    @Mock
    private S3Client s3Client;

    private S3StorageService service;

    @BeforeEach
    void setUp() {
        var props = new AppProperties(
                new AppProperties.AwsProperties("us-east-1",
                        new AppProperties.S3Properties("unit-test-bucket", "", false)),
                new AppProperties.DatabaseProperties("localhost", 5432, "appdb", "user", "pass"));
        service = new S3StorageService(s3Client, props);
    }

    @Test
    void delegatesOperationsToConfiguredBucket() {
        when(s3Client.headBucket(any(HeadBucketRequest.class)))
                .thenReturn(HeadBucketResponse.builder().build());
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder()
                        .contents(S3Object.builder()
                                .key("demo.txt")
                                .size(5L)
                                .lastModified(Instant.parse("2026-12-10T20:00:00Z"))
                                .build())
                        .build());
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().eTag("\"abc\"").build());
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenReturn(ResponseBytes.fromByteArray(
                        GetObjectResponse.builder().build(),
                        "hello".getBytes(StandardCharsets.UTF_8)));

        service.verifyBucketAccess();
        verify(s3Client).headBucket(HeadBucketRequest.builder().bucket("unit-test-bucket").build());

        List<S3StorageService.S3ObjectSummary> items = service.listObjects();
        assertThat(items).hasSize(1);
        assertThat(items.getFirst().key()).isEqualTo("demo.txt");

        String etag = service.putObject("demo.txt", "hello");
        assertThat(etag).isEqualTo("\"abc\"");

        String body = service.getObject("demo.txt");
        assertThat(body).isEqualTo("hello");
    }
}
