package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import java.util.Arrays;
import java.util.Optional;

/** Port to whatever writes down what the owner says. */
public interface SpeechTranscriber {

  /** What browsers record. */
  enum Format {
    WEBM("audio/webm", "webm"),
    MP4("audio/mp4", "mp4"),
    OGG("audio/ogg", "ogg"),
    WAV("audio/wav", "wav"),
    MP3("audio/mpeg", "mp3");

    private final String contentType;
    private final String ending;

    Format(String contentType, String ending) {
      this.contentType = contentType;
      this.ending = ending;
    }

    public String contentType() {
      return contentType;
    }

    public String ending() {
      return ending;
    }

    static Optional<Format> of(String contentType) {
      return Arrays.stream(values())
          .filter(each -> each.contentType.equalsIgnoreCase(contentType))
          .findFirst();
    }
  }

  record Recording(Format format, byte[] content) {}

  boolean available();

  String name();

  /**
   * Fails in the same ways as the analyst.
   *
   * @return blank when nothing was said
   * @throws AnalysisImpossibleException when trying again would not help
   */
  String transcribe(Recording recording);
}
