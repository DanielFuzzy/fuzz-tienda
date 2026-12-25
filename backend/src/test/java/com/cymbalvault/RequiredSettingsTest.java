package com.cymbalvault;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;

class RequiredSettingsTest {

  private final MockEnvironment settings =
      new MockEnvironment()
          .withProperty("CYMBAL_DB_URL", "jdbc:postgresql://db/vault")
          .withProperty("CYMBAL_DB_USERNAME", "vault")
          .withProperty("CYMBAL_DB_PASSWORD", "secret-value")
          .withProperty("CYMBAL_PUBLIC_URL", "https://cymbals.test")
          .withProperty("CYMBAL_MEDIA_BUCKET", "bucket")
          .withProperty("CYMBAL_MEDIA_REGION", "eu-central-1");

  @Test
  void acceptsACompleteConfigurationAndTheDevProfile() {
    assertThatCode(() -> check(settings)).doesNotThrowAnyException();
    MockEnvironment dev = new MockEnvironment();
    dev.setActiveProfiles("dev");
    assertThatCode(() -> check(dev)).doesNotThrowAnyException();
  }

  @Test
  void namesWhatIsMissingOrStillAPlaceholderButNeverAValue() {
    settings.setProperty("CYMBAL_MEDIA_BUCKET", "");
    settings.setProperty("CYMBAL_PUBLIC_URL", "https://vault.example.com");
    settings.setProperty("AWS_ACCESS_KEY_ID", "change-me");
    assertThatThrownBy(() -> check(settings))
        .hasMessageContaining("CYMBAL_MEDIA_BUCKET, CYMBAL_PUBLIC_URL, AWS_ACCESS_KEY_ID")
        .hasMessageNotContaining("CYMBAL_DB_URL")
        .hasMessageNotContaining("secret-value");
  }

  @Test
  void rejectsAnAddressWithoutADomain() {
    settings.setProperty("CYMBAL_PUBLIC_URL", "https://");
    assertThatThrownBy(() -> check(settings)).hasMessageContaining("CYMBAL_PUBLIC_URL");
  }

  private static void check(MockEnvironment environment) {
    GenericApplicationContext context = new GenericApplicationContext();
    context.setEnvironment(environment);
    new RequiredSettings().initialize(context);
  }
}
