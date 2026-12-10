package com.eksblueprint.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

/**
 * Configures the AWS SDK v2 {@link S3Client} bean using {@link DefaultCredentialsProvider}.
 * On AWS EKS, the default credential chain resolves IRSA web identity tokens automatically;
 * for local verification, an optional custom S3 endpoint override can be supplied.
 */
@Configuration
public class AwsS3Config {

    /**
     * Builds the application-wide {@link S3Client}.
     *
     * @param properties Application properties containing region, endpoint, and path-style flags.
     * @return Configured {@link S3Client}.
     */
    @Bean
    public S3Client s3Client(AppProperties properties) {
        AppProperties.AwsProperties aws = properties.aws();
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(DefaultCredentialsProvider.create());

        String endpoint = aws.s3().endpoint();
        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint.trim()));
        }

        if (aws.s3().pathStyleAccess()) {
            builder.serviceConfiguration(S3Configuration.builder()
                    .pathStyleAccessEnabled(true)
                    .build());
        }

        return builder.build();
    }
}
