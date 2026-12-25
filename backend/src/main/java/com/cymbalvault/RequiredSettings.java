package com.cymbalvault;

import java.util.List;
import java.util.stream.Stream;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * Stops the start when a setting is missing or still a placeholder, and names all of them. Spring
 * itself would carry on with the text "${NAME}" as the value.
 */
class RequiredSettings implements ApplicationContextInitializer<ConfigurableApplicationContext> {

  private static final List<String> REQUIRED =
      List.of(
          "CYMBAL_DB_URL",
          "CYMBAL_DB_USERNAME",
          "CYMBAL_DB_PASSWORD",
          "CYMBAL_PUBLIC_URL",
          "CYMBAL_MEDIA_BUCKET",
          "CYMBAL_MEDIA_REGION");

  /** May be absent, because a host can also provide a role. */
  private static final List<String> OPTIONAL =
      List.of("AWS_ACCESS_KEY_ID", "AWS_SECRET_ACCESS_KEY");

  @Override
  public void initialize(ConfigurableApplicationContext context) {
    Environment environment = context.getEnvironment();
    if (environment.acceptsProfiles(Profiles.of("dev"))) {
      return;
    }
    List<String> unusable =
        Stream.concat(
                REQUIRED.stream().filter(name -> environment.getProperty(name, "").isBlank()),
                Stream.concat(REQUIRED.stream(), OPTIONAL.stream())
                    .filter(name -> isPlaceholder(environment.getProperty(name, ""))))
            .toList();
    if (!unusable.isEmpty()) {
      throw new IllegalStateException(
          "Set these environment variables, see .env.example: " + String.join(", ", unusable));
    }
  }

  /** Includes the address that a host makes up before it has given the service a domain. */
  private static boolean isPlaceholder(String value) {
    return value.equals("change-me")
        || value.endsWith("//vault.example.com")
        || value.equals("https://");
  }
}
