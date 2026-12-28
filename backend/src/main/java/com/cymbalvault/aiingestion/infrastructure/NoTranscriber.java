package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.SpeechTranscriber;

/** For providers that don't turn speech into text. The owner types instead. */
record NoTranscriber(String name) implements SpeechTranscriber {

  @Override
  public boolean available() {
    return false;
  }

  @Override
  public String transcribe(Recording recording) {
    throw new AnalysisImpossibleException("Speech is not set up");
  }
}
