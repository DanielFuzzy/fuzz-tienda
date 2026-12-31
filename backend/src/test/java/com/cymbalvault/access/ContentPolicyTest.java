package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ContentPolicyTest {

  private final FileOrigins files =
      new FileOrigins(
          List.of("https://files.example"), new FileOrigins.Bucket("b", "r", "", false));

  @Test
  void allowsNothingOfGoogleWhileItIsOff() {
    assertThat(SecurityConfiguration.policy(files, false))
        .doesNotContain("google")
        .doesNotContain("frame-src")
        .contains("script-src 'self';");
  }

  @Test
  void allowsGooglesButtonWhenItIsOn() {
    assertThat(SecurityConfiguration.policy(files, true))
        .contains("script-src 'self' https://accounts.google.com/gsi/client;")
        .contains("style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/style;")
        .contains("connect-src 'self' https://files.example https://accounts.google.com/gsi/;")
        .contains("frame-src https://accounts.google.com/gsi/")
        .contains("frame-ancestors 'none'");
  }
}
