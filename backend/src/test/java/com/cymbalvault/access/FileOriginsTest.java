package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.access.FileOrigins.Bucket;
import java.util.List;
import org.junit.jupiter.api.Test;

class FileOriginsTest {

  @Test
  void followFromTheBucket() {
    assertThat(origins(new Bucket("vault", "eu-central-1", "", false)))
        .containsExactly(
            "https://vault.s3.eu-central-1.amazonaws.com", "https://vault.s3.amazonaws.com");
    assertThat(origins(new Bucket("vault", "auto", "https://t3.storageapi.dev", false)))
        .containsExactly("https://vault.t3.storageapi.dev");
    assertThat(origins(new Bucket("vault", "auto", "http://files.localhost:7070/", true)))
        .containsExactly("http://files.localhost:7070");
  }

  @Test
  void canBeGivenInstead() {
    assertThat(
            new FileOrigins(List.of("https://cdn.test"), new Bucket("v", "auto", null, false))
                .all())
        .containsExactly("https://cdn.test");
  }

  private static List<String> origins(Bucket bucket) {
    return new FileOrigins(List.of(), bucket).all();
  }
}
