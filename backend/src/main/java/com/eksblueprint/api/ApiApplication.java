package com.eksblueprint.api;

import com.eksblueprint.api.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the EKS Java Spring Boot API.
 * Exposes health probes, runtime database configuration diagnostics, and AWS S3 object endpoints.
 */
@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class ApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }
}
