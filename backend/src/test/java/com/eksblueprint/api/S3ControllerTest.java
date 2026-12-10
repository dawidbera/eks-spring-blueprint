package com.eksblueprint.api;

import com.eksblueprint.api.controller.S3Controller;
import com.eksblueprint.api.service.S3StorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(S3Controller.class)
class S3ControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private S3StorageService storageService;

    @Test
    void s3HealthReturnsUpWhenBucketAccessible() throws Exception {
        doNothing().when(storageService).verifyBucketAccess();
        when(storageService.getBucketName()).thenReturn("eks-bucket");

        mockMvc.perform(get("/api/v1/s3/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.bucket").value("eks-bucket"));
    }

    @Test
    void listPutAndGetObjectWorkAsExpected() throws Exception {
        when(storageService.getBucketName()).thenReturn("eks-bucket");
        when(storageService.listObjects()).thenReturn(List.of(
                new S3StorageService.S3ObjectSummary("hello.txt", 12L, Instant.parse("2026-12-10T20:00:00Z"))));
        when(storageService.putObject("hello.txt", "hello-eks")).thenReturn("\"etag-123\"");
        when(storageService.getObject("hello.txt")).thenReturn("hello-eks");

        mockMvc.perform(get("/api/v1/s3/objects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.objects[0].key").value("hello.txt"));

        mockMvc.perform(put("/api/v1/s3/objects/hello.txt")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("hello-eks"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("hello.txt"))
                .andExpect(jsonPath("$.etag").value("\"etag-123\""));

        mockMvc.perform(get("/api/v1/s3/objects/hello.txt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("hello-eks"));
    }

    @Test
    void missingKeyReturnsNotFoundAndSdkFailureReturnsBadGateway() throws Exception {
        when(storageService.getObject("missing.txt"))
                .thenThrow(NoSuchKeyException.builder().message("Missing").build());

        mockMvc.perform(get("/api/v1/s3/objects/missing.txt"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("S3 object not found"));

        doThrow(SdkClientException.create("Unable to load credentials"))
                .when(storageService).verifyBucketAccess();

        mockMvc.perform(get("/api/v1/s3/health"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("AWS S3 request failed"));
    }
}
