package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.SpeechTranscriber.Format;
import com.cymbalvault.aiingestion.application.SpeechTranscriber.Recording;
import com.cymbalvault.shared.domain.RuleViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Turns speech into text for the owner to read and correct. Keeps neither of them. */
@Service
public class SpeechService {

  /** Far more than the few minutes that the page records. */
  public static final int MAX_BYTES = 10 * 1024 * 1024;

  private static final Logger log = LoggerFactory.getLogger(SpeechService.class);

  private final SpeechTranscriber transcriber;

  SpeechService(SpeechTranscriber transcriber) {
    this.transcriber = transcriber;
  }

  public boolean available() {
    return transcriber.available();
  }

  public String transcribe(String contentType, byte[] content) {
    if (!transcriber.available()) {
      throw new RuleViolationException("speech_not_set_up", "Speech is not set up. Type the note");
    }
    Format format =
        Format.of(contentType)
            .orElseThrow(() ->
                new RuleViolationException(
                    "recording_not_supported", "This kind of recording is not supported"));
    if (content.length > MAX_BYTES) {
      throw new RuleViolationException("recording_too_long", "The recording is too long");
    }
    String text = content.length == 0 ? "" : written(new Recording(format, content));
    if (text.isBlank()) {
      throw new RuleViolationException("nothing_heard", "Nothing was heard. Try it again");
    }
    return text.strip();
  }

  private String written(Recording recording) {
    try {
      return transcriber.transcribe(recording);
    } catch (AnalysisImpossibleException exception) {
      throw new RuleViolationException("speech_not_understood", exception.getMessage());
    } catch (RuntimeException exception) {
      log.warn("Speech could not be turned into text", exception);
      throw new RuleViolationException(
          "speech_unreachable", transcriber.name() + " could not be reached. Try again later");
    }
  }
}
