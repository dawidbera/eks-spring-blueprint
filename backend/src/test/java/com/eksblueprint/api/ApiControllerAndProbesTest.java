package com.eksblueprint.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.services.s3.S3Client;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.aws.region=eu-central-1",
        "app.aws.s3.bucket=test-eks-bucket",
        "app.database.host=db.internal",
        "app.database.port=5432",
        "app.database.name=orders",
        "app.database.username=app_user",
        "app.database.password=super-secret-value"
})
class ApiControllerAndProbesTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private S3Client s3Client;

    @Test
    void livenessProbeReturnsUp() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void readinessProbeReturnsUp() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void infoAndDbStatusExposeMetadataWithoutLeakingPassword() throws Exception {
        mockMvc.perform(get("/api/v1/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("eks-java-api"))
                .andExpect(jsonPath("$.awsRegion").value("eu-central-1"))
                .andExpect(jsonPath("$.s3Bucket").value("test-eks-bucket"))
                .andExpect(jsonPath("$.database.credentialsConfigured").value(true))
                .andExpect(content().string(not(containsString("super-secret-value"))));

        mockMvc.perform(get("/api/v1/db/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.host").value("db.internal"))
                .andExpect(jsonPath("$.port").value(5432))
                .andExpect(jsonPath("$.database").value("orders"))
                .andExpect(jsonPath("$.username").value("app_user"))
                .andExpect(jsonPath("$.passwordConfigured").value(true))
                .andExpect(jsonPath("$.status").value("CONFIGURED"))
                .andExpect(content().string(not(containsString("super-secret-value"))));
    }
}
