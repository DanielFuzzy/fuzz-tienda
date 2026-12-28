package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.SpeechTranscriber;
import com.openai.client.OpenAIClient;
import com.openai.core.MultipartField;
import com.openai.errors.BadRequestException;
import com.openai.models.audio.AudioModel;
import com.openai.models.audio.AudioResponseFormat;
import com.openai.models.audio.transcriptions.Transcription;
import com.openai.models.audio.transcriptions.TranscriptionCreateParams;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.DisposableBean;

/** OpenAI's speech to text, with the same account as {@link OpenAiAnalyst}. */
class OpenAiTranscriber implements SpeechTranscriber, DisposableBean {

  /** Names that are easily misheard. Only hints: nothing is written that was not said. */
  private static final List<String> WORDS =
      List.of(
          "Zildjian",
          "Sabian",
          "Paiste",
          "Meinl",
          "Istanbul Agop",
          "Istanbul Mehmet",
          "Bosphorus",
          "UFIP",
          "Wuhan",
          "Dream",
          "hi-hat",
          "ride",
          "crash",
          "splash",
          "china",
          "keyhole");

  private final OpenAIClient client;

  OpenAiTranscriber(AiProperties properties) {
    // The owner is waiting for it.
    this.client = properties.hasKey() ? OpenAi.connect(properties, Duration.ofSeconds(45)) : null;
  }

  @Override
  public boolean available() {
    return client != null;
  }

  @Override
  public String name() {
    return "OpenAI";
  }

  @Override
  public String transcribe(Recording recording) {
    if (client == null) {
      throw new AnalysisImpossibleException("Speech is not set up");
    }
    // The name matters, because OpenAI tells the format by its ending.
    TranscriptionCreateParams request =
        TranscriptionCreateParams.builder()
            .file(
                MultipartField.<InputStream>builder()
                    .value(new ByteArrayInputStream(recording.content()))
                    .filename("note." + recording.format().ending())
                    .contentType(recording.format().contentType())
                    .build())
            .model(AudioModel.GPT_TRANSCRIBE)
            // Either can be spoken, whatever the language of the pages.
            .languages(List.of("es", "en"))
            .keywords(WORDS)
            .responseFormat(AudioResponseFormat.JSON)
            .build();
    return OpenAi.call(() -> {
      try {
        return client
            .audio()
            .transcriptions()
            .create(request)
            .transcription()
            .flatMap(Transcription::text)
            .orElse("");
      } catch (BadRequestException exception) {
        // Usually too short, or silent.
        throw new AnalysisImpossibleException(
            "The recording could not be understood. Try it again");
      }
    });
  }

  @Override
  public void destroy() {
    if (client != null) {
      client.close();
    }
  }
}
