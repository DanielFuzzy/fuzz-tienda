package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.studio.api.ScenePainter;
import com.openai.client.OpenAIClient;
import com.openai.core.http.HttpResponseFor;
import com.openai.models.images.ImageGenerateParams;
import com.openai.models.images.ImageGenerateParams.OutputFormat;
import com.openai.models.images.ImageGenerateParams.Quality;
import com.openai.models.images.ImageGenerateParams.Size;
import com.openai.models.images.ImagesResponse;
import java.time.Duration;
import java.util.Base64;
import org.springframework.beans.factory.DisposableBean;

/** OpenAI's pictures, with the same account as {@link OpenAiAnalyst}. Sends words only. */
class OpenAiPainter implements ScenePainter, DisposableBean {

  private final OpenAIClient client;
  private final String model;

  OpenAiPainter(AiProperties properties) {
    this.client = properties.hasKey() ? OpenAi.connect(properties, Duration.ofMinutes(4)) : null;
    this.model = properties.imageModel();
  }

  @Override
  public boolean available() {
    return client != null;
  }

  @Override
  public String provider() {
    return "OpenAI";
  }

  @Override
  public String model() {
    return model;
  }

  @Override
  public Painted paint(String description) {
    if (client == null) {
      throw new PaintingImpossibleException("Painting rooms is not set up");
    }
    ImageGenerateParams request =
        ImageGenerateParams.builder()
            .model(model)
            .prompt(description)
            .n(1)
            // The closest to four by five. The rest is cut away.
            .size(Size._1024X1536)
            .quality(Quality.HIGH)
            .outputFormat(OutputFormat.PNG)
            .build();
    try {
      HttpResponseFor<ImagesResponse> response =
          OpenAi.call(() -> client.images().withRawResponse().generate(request));
      ImagesResponse answer = response.parse();
      String picture =
          answer.data().stream()
              .flatMap(all -> all.stream().limit(1))
              .flatMap(image -> image.b64Json().stream())
              .findFirst()
              .orElseThrow(
                  () -> new PaintingImpossibleException("OpenAI returned no picture. Try again"));
      return new Painted(
          Base64.getDecoder().decode(picture),
          answer.model().orElse(model),
          response.requestId().orElse(null),
          answer.usage().flatMap(ImagesResponse.Usage::totalTokens).orElse(null));
    } catch (AnalysisImpossibleException exception) {
      throw new PaintingImpossibleException(exception.getMessage());
    }
  }

  @Override
  public void destroy() {
    if (client != null) {
      client.close();
    }
  }
}
