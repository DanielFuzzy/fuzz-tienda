package com.cymbalvault.aiingestion.infrastructure;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The account with the AI provider. Everything is optional.
 *
 * @param url only for tests, which talk to a stand-in
 */
@ConfigurationProperties("cymbal-vault.ai")
record AiProperties(String apiKey, String model, URI url) {

  /** What .env.example contains until somebody puts a real key there. */
  private static final String PLACEHOLDER = "change-me";

  boolean hasKey() {
    return apiKey != null && !apiKey.isBlank() && !apiKey.strip().equals(PLACEHOLDER);
  }

  @Override
  public String toString() {
    return "AiProperties[model=" + model + "]";
  }
}
