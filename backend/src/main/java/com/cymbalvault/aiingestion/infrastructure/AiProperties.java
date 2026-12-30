package com.cymbalvault.aiingestion.infrastructure;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The account with the AI provider. Everything is optional.
 *
 * @param model empty for the usual one of the provider
 * @param imageModel paints empty rooms for photoshoots. Only OpenAI has one
 * @param url only for tests, which talk to a stand-in
 */
@ConfigurationProperties("cymbal-vault.ai")
record AiProperties(
    @DefaultValue("openai") Provider provider,
    String apiKey,
    String model,
    String imageModel,
    URI url) {

  enum Provider {
    OPENAI("gpt-6.3-astra"),
    CLAUDE("claude-opus-5-6");

    private final String usualModel;

    Provider(String usualModel) {
      this.usualModel = usualModel;
    }
  }

  /** What .env.example contains until somebody puts a real key there. */
  private static final String PLACEHOLDER = "change-me";

  private static final String USUAL_IMAGE_MODEL = "gpt-image-2.6-sunburst";

  AiProperties {
    model = model == null || model.isBlank() ? provider.usualModel : model.strip();
    imageModel =
        imageModel == null || imageModel.isBlank() ? USUAL_IMAGE_MODEL : imageModel.strip();
  }

  boolean hasKey() {
    return apiKey != null && !apiKey.isBlank() && !apiKey.strip().equals(PLACEHOLDER);
  }

  @Override
  public String toString() {
    return "AiProperties[provider=" + provider + ", model=" + model + "]";
  }
}
