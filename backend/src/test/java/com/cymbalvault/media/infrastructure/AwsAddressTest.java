package com.cymbalvault.media.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** Signing works offline, so the addresses for AWS can be checked without an account. */
class AwsAddressTest {

  @ParameterizedTest
  @ValueSource(strings = {"us-east-1", "eu-central-1"})
  void signedAddressesAreAllowedByTheContentSecurityPolicy(String region) {
    MediaProperties media =
        new MediaProperties("my-vault", region, null, false, "test-key", "test-secret", List.of());
    MediaStoreConfiguration configuration = new MediaStoreConfiguration();
    try (S3Client client = configuration.s3Client(media);
        S3Presigner presigner = configuration.s3Presigner(media, client)) {
      URI address =
          URI.create(
              presigner
                  .presignGetObject(request ->
                      request
                          .signatureDuration(Duration.ofMinutes(5))
                          .getObjectRequest(get -> get.bucket("my-vault").key("a.webp")))
                  .url()
                  .toString());

      // The two forms in FileOrigins.
      assertThat("https://" + address.getHost())
          .isIn(
              "https://my-vault.s3." + region + ".amazonaws.com",
              "https://my-vault.s3.amazonaws.com");
    }
  }

  @Test
  void otherServicesGetTheBucketInTheHostName() {
    MediaProperties media =
        new MediaProperties(
            "my-vault",
            "auto",
            URI.create("https://t3.storageapi.dev"),
            false,
            "test-key",
            "test-secret",
            List.of());
    MediaStoreConfiguration configuration = new MediaStoreConfiguration();
    try (S3Client client = configuration.s3Client(media);
        S3Presigner presigner = configuration.s3Presigner(media, client)) {
      String address =
          new S3MediaStore(client, presigner, media)
              .allowUpload("temporary/a/upload", "image/png", 3)
              .url();
      assertThat(address)
          .startsWith("https://my-vault.t3.storageapi.dev/temporary/a/upload?")
          .doesNotContain("x-amz-checksum", "x-amz-sdk");
    }
  }
}
