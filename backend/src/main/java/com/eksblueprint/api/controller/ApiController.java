package com.eksblueprint.api.controller;

import com.eksblueprint.api.config.AppProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;

/**
 * Exposes pod runtime metadata and sanitized database configuration read from environment variables.
 */
@RestController
@RequestMapping("/api/v1")
public class ApiController {

    private final AppProperties properties;

    public ApiController(AppProperties properties) {
        this.properties = properties;
    }

    /**
     * Returns service identity, pod hostname, AWS target metadata, and whether DB credentials are populated.
     *
     * @return Runtime metadata map without exposing secret values.
     */
    @GetMapping("/info")
    public Map<String, Object> info() {
        AppProperties.DatabaseProperties db = properties.database();
        boolean dbConfigured = hasText(db.username()) && hasText(db.password());

        return Map.of(
                "service", "eks-java-api",
                "pod", resolveHostname(),
                "awsRegion", properties.aws().region(),
                "s3Bucket", properties.aws().s3().bucket(),
                "database", Map.of(
                        "host", db.host(),
                        "port", db.port(),
                        "name", db.name(),
                        "username", hasText(db.username()) ? db.username() : "unset",
                        "credentialsConfigured", dbConfigured
                )
        );
    }

    /**
     * Reports database connection settings sourced from Kubernetes Secret environment variables.
     * Never returns the raw {@code DB_PASSWORD} value.
     *
     * @return Sanitized database configuration status.
     */
    @GetMapping("/db/status")
    public Map<String, Object> databaseStatus() {
        AppProperties.DatabaseProperties db = properties.database();
        boolean hasUser = hasText(db.username());
        boolean hasPass = hasText(db.password());

        return Map.of(
                "host", db.host(),
                "port", db.port(),
                "database", db.name(),
                "username", hasUser ? db.username() : "unset",
                "passwordConfigured", hasPass,
                "status", (hasUser && hasPass) ? "CONFIGURED" : "INCOMPLETE"
        );
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String resolveHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException ex) {
            return "unknown";
        }
    }
}
