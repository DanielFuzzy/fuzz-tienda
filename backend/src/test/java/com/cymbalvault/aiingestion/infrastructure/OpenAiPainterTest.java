package com.cymbalvault.aiingestion.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.aiingestion.infrastructure.AiProperties.Provider;
import com.cymbalvault.studio.api.ScenePainter.PaintingImpossibleException;
import com.openai.errors.InternalServerException;
import java.io.IOException;
import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The real SDK against a stand-in for the service. Nothing is ever painted in a test. */
class OpenAiPainterTest {

  private AiServiceStub service;
  private OpenAiPainter painter;

  @BeforeEach
  void start() throws IOException {
    service = new AiServiceStub();
    painter =
        new OpenAiPainter(
            new AiProperties(
                Provider.OPENAI, "key", null, "my-model", URI.create(service.address())));
  }

  @AfterEach
  void stop() {
    painter.destroy();
    service.stop();
  }

  @Test
  void withoutAKeyNobodyPaints() {
    var unset = new OpenAiPainter(new AiProperties(Provider.OPENAI, "change-me", null, null, null));
    assertThat(unset.available()).isFalse();
    assertThatThrownBy(() -> unset.paint("A room")).isInstanceOf(PaintingImpossibleException.class);
    assertThat(new NoPainter("Claude (Anthropic)").available()).isFalse();
  }

  @Test
  void onlyWordsAreSentAndThePictureComesBack() {
    service.painted = "a picture".getBytes();
    var painted = painter.paint("An empty room");
    assertThat(painted.picture()).isEqualTo("a picture".getBytes());
    assertThat(painted.model()).isEqualTo("my-model");
    assertThat(painted.generationId()).isEqualTo("req_1");
    assertThat(painted.tokens()).isEqualTo(7);
    assertThat(service.paintings).hasSize(1);
    assertThat(service.paintings.getFirst())
        .contains("An empty room", "my-model", "1024x1536")
        .doesNotContain("\"image\"", "base64");
  }

  @ParameterizedTest
  @CsvSource({"400, could not work with this", "401, did not accept the API key"})
  void explainsWhatWentWrong(int status, String message) {
    service.paintStatus = status;
    assertThatThrownBy(() -> painter.paint("A room"))
        .isInstanceOf(PaintingImpossibleException.class)
        .hasMessageContaining(message);
  }

  @Test
  void anEmptyAnswerIsAFailureAndAnOutageIsTriedAgain() {
    assertThatThrownBy(() -> painter.paint("A room"))
        .isInstanceOf(PaintingImpossibleException.class);
    service.paintStatus = 500;
    assertThatThrownBy(() -> painter.paint("A room")).isInstanceOf(InternalServerException.class);
  }
}
