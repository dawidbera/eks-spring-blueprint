package com.eksblueprint.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed configuration properties bound from environment variables and Kubernetes ConfigMaps/Secrets.
 *
 * @param aws      AWS SDK and S3 bucket configuration.
 * @param database Database connection parameters populated via External Secrets Operator.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(AwsProperties aws, DatabaseProperties database) {

    /**
     * AWS runtime configuration.
     *
     * @param region AWS region used by the S3 client.
     * @param s3     Target S3 bucket and optional local endpoint override.
     */
    public record AwsProperties(String region, S3Properties s3) {
    }

    /**
     * S3 bucket and endpoint settings.
     *
     * @param bucket          Target S3 bucket name.
     * @param endpoint        Optional custom S3 endpoint URL for local testing (empty on AWS EKS).
     * @param pathStyleAccess Enables path-style S3 requests required by MinIO/LocalStack.
     */
    public record S3Properties(String bucket, String endpoint, boolean pathStyleAccess) {
    }

    /**
     * Database credential configuration read from Kubernetes Secret environment variables.
     *
     * @param host     Database hostname.
     * @param port     Database TCP port.
     * @param name     Database schema/name.
     * @param username Database username.
     * @param password Database password (never serialized in API responses).
     */
    public record DatabaseProperties(String host, int port, String name, String username, String password) {
    }
}
