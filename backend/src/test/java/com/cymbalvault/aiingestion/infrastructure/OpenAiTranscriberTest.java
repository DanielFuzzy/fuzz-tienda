package com.cymbalvault.aiingestion.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.SpeechTranscriber.Format;
import com.cymbalvault.aiingestion.application.SpeechTranscriber.Recording;
import com.cymbalvault.aiingestion.infrastructure.AiProperties.Provider;
import java.io.IOException;
import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The real SDK against a stand-in for the service. */
class OpenAiTranscriberTest {

  private static final Recording RECORDING = new Recording(Format.MP4, "sound".getBytes());

  private AiServiceStub service;
  private OpenAiTranscriber transcriber;

  @BeforeEach
  void start() throws IOException {
    service = new AiServiceStub();
    transcriber =
        new OpenAiTranscriber(
            new AiProperties(Provider.OPENAI, "key", null, null, URI.create(service.address())));
  }

  @AfterEach
  void stop() {
    transcriber.destroy();
    service.stop();
  }

  @Test
  void isNotAvailableWithoutAKey() {
    var unset =
        new OpenAiTranscriber(new AiProperties(Provider.OPENAI, "change-me", null, null, null));
    assertThat(unset.available()).isFalse();
  }

  @Test
  void sendsTheRecordingWithItsFormat() {
    service.speech = "Es un Paiste de veinte";
    assertThat(transcriber.transcribe(RECORDING)).isEqualTo("Es un Paiste de veinte");
    assertThat(service.authorization).isEqualTo("Bearer key");
    assertThat(service.requests.getFirst())
        .contains("filename=\"note.mp4\"", "audio/mp4", "sound", "gpt-transcribe", "Zildjian")
        // The model accepts only the plural.
        .contains("name=\"languages")
        .doesNotContain("name=\"language\"");
  }

  @ParameterizedTest
  @CsvSource({"400, could not be understood", "401, did not accept the API key"})
  void explainsWhatWentWrong(int status, String message) {
    service.status = status;
    assertThatThrownBy(() -> transcriber.transcribe(RECORDING))
        .isInstanceOf(AnalysisImpossibleException.class)
        .hasMessageContaining(message);
  }
}
