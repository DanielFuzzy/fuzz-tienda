package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.application.CymbalCutter;
import com.cymbalvault.studio.domain.Measurements;
import com.cymbalvault.studio.domain.Measurements.Extent;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Talks to the vault's own cut-out service. */
@Component
class HttpCymbalCutter implements CymbalCutter {

  private static final Logger log = LoggerFactory.getLogger(HttpCymbalCutter.class);

  /** Longer than the service gives itself, and well below the lease of the outbox. */
  private static final Duration PATIENCE = Duration.ofMinutes(8);

  /** What a version of the service from before pairs doesn't send is null or false. */
  record Answer(
      int width,
      int height,
      double subjectShare,
      Double rimInSight,
      Double roundness,
      boolean holeFound,
      double edgeWidth,
      String fingerprint,
      Double rimDiameter,
      Integer subjectWidth,
      Integer subjectHeight,
      Double brightness,
      boolean pair,
      Double sizeRatio,
      Double leftOut,
      byte[] mask,
      byte[] parts,
      byte[] preview) {

    Extent extent() {
      return subjectWidth == null || subjectHeight == null
          ? null
          : new Extent(rimDiameter, subjectWidth, subjectHeight, brightness, sizeRatio, leftOut);
    }
  }

  record Problem(String detail) {}

  private final CutOutProperties properties;
  private final JsonMapper json;
  private final HttpClient client =
      HttpClient.newBuilder()
          .version(HttpClient.Version.HTTP_1_1)
          .connectTimeout(Duration.ofSeconds(20))
          .build();

  HttpCymbalCutter(CutOutProperties properties, JsonMapper json) {
    this.properties = properties;
    this.json = json;
  }

  @Override
  public boolean available() {
    return properties.complete();
  }

  @Override
  public CutOut cut(byte[] png, boolean pair) {
    if (!available()) {
      throw new CuttingImpossibleException("Cutting out is not set up");
    }
    HttpResponse<byte[]> response = send(png, pair);
    switch (response.statusCode()) {
      case 200 -> {
        Answer answer = json.readValue(response.body(), Answer.class);
        if (answer.pair() != pair) {
          throw new IllegalStateException("The cut-out service is not up to date yet");
        }
        return new CutOut(
            new Measurements(
                answer.width(),
                answer.height(),
                answer.subjectShare(),
                answer.rimInSight(),
                answer.roundness(),
                answer.holeFound(),
                answer.edgeWidth(),
                Long.parseUnsignedLong(answer.fingerprint(), 16),
                answer.extent()),
            answer.mask(),
            answer.parts(),
            answer.preview());
      }
      case 401 -> {
        log.warn("The cut-out service refused the token. Both sides need the same one");
        throw new CuttingImpossibleException(
            "The cut-out service refused the vault. Check the setup");
      }
      case 422 ->
          throw new CuttingImpossibleException(
              json.readValue(response.body(), Problem.class).detail());
      default ->
          throw new IllegalStateException(
              "The cut-out service answered with " + response.statusCode());
    }
  }

  private HttpResponse<byte[]> send(byte[] png, boolean pair) {
    HttpRequest request =
        HttpRequest.newBuilder(properties.url().resolve(pair ? "/cut-out?pair=true" : "/cut-out"))
            .header("Authorization", "Bearer " + properties.token().strip())
            .header("Content-Type", "image/png")
            .timeout(PATIENCE)
            .POST(BodyPublishers.ofByteArray(png))
            .build();
    try {
      return client.send(request, BodyHandlers.ofByteArray());
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Cutting out was interrupted");
    }
  }
}
