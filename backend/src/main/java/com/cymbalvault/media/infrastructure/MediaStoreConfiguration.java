package com.cymbalvault.media.infrastructure;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration(proxyBeanMethods = false)
class MediaStoreConfiguration {

  @Bean
  S3Client s3Client(MediaProperties media) {
    return S3Client.builder()
        .region(Region.of(media.region()))
        .credentialsProvider(credentials(media))
        .endpointOverride(media.endpoint())
        .forcePathStyle(media.pathStyle())
        // Newer checksums are an addition by AWS that other services may not know.
        .requestChecksumCalculation(
            media.endpoint() == null
                ? RequestChecksumCalculation.WHEN_SUPPORTED
                : RequestChecksumCalculation.WHEN_REQUIRED)
        .responseChecksumValidation(
            media.endpoint() == null
                ? ResponseChecksumValidation.WHEN_SUPPORTED
                : ResponseChecksumValidation.WHEN_REQUIRED)
        .build();
  }

  @Bean
  S3Presigner s3Presigner(MediaProperties media, S3Client client) {
    return S3Presigner.builder()
        .region(Region.of(media.region()))
        .credentialsProvider(credentials(media))
        .endpointOverride(media.endpoint())
        .s3Client(client)
        // Not taken over from the client.
        .serviceConfiguration(
            S3Configuration.builder().pathStyleAccessEnabled(media.pathStyle()).build())
        .build();
  }

  private static AwsCredentialsProvider credentials(MediaProperties media) {
    return media.accessKey() == null
        ? DefaultCredentialsProvider.builder().build()
        : StaticCredentialsProvider.create(
            AwsBasicCredentials.create(media.accessKey(), media.secretKey()));
  }
}
