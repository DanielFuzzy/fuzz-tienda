package com.cymbalvault.media.infrastructure;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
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
        .forcePathStyle(media.endpoint() != null)
        .build();
  }

  @Bean
  S3Presigner s3Presigner(MediaProperties media, S3Client client) {
    return S3Presigner.builder()
        .region(Region.of(media.region()))
        .credentialsProvider(credentials(media))
        .endpointOverride(media.endpoint())
        .s3Client(client)
        // Not taken over from the client. AWS wants the bucket in the host name, the stand-in not.
        .serviceConfiguration(
            S3Configuration.builder().pathStyleAccessEnabled(media.endpoint() != null).build())
        .build();
  }

  private static AwsCredentialsProvider credentials(MediaProperties media) {
    return media.accessKey() == null
        ? DefaultCredentialsProvider.builder().build()
        : StaticCredentialsProvider.create(
            AwsBasicCredentials.create(media.accessKey(), media.secretKey()));
  }
}
