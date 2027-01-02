package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.api.CymbalNotes;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.NotedCymbal;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.NotedType;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.StatedCondition;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Changes only what the note is about: anything left empty or out of range stays as it was. */
@Component
class NoteReader implements CymbalNotes {

  private static final Logger log = LoggerFactory.getLogger(NoteReader.class);

  private static final int LONGEST_NOTE = 4000;
  private static final int LONGEST_NAME = 120;

  private final CymbalAnalyst analyst;
  private final SpeechService speech;

  NoteReader(CymbalAnalyst analyst, SpeechService speech) {
    this.analyst = analyst;
    this.speech = speech;
  }

  @Override
  public boolean available() {
    return analyst.available();
  }

  @Override
  public boolean listens() {
    return speech.available();
  }

  @Override
  public Described correct(Described cymbal, String note) {
    String said = Text.required(note, "Note", LONGEST_NOTE);
    NotedCymbal noted = ask(words(cymbal), said);
    return new Described(
        or(noted.manufacturer(), cymbal.manufacturer()),
        or(noted.productLine(), cymbal.productLine()),
        or(noted.modelName(), cymbal.modelName()),
        noted.type() == null || noted.type() == NotedType.UNKNOWN
            ? cymbal.type()
            : noted.type().name(),
        noted.diameterInches() < 4 || noted.diameterInches() > 80
            ? cymbal.diameterInches()
            : BigDecimal.valueOf(noted.diameterInches()).setScale(1, RoundingMode.HALF_UP),
        noted.condition() == null || noted.condition() == StatedCondition.UNKNOWN
            ? cymbal.grade()
            : noted.condition().name(),
        noted.defects() < 0 ? cymbal.defects() : Math.min(noted.defects(), 20));
  }

  private NotedCymbal ask(String cymbal, String note) {
    try {
      return analyst.readNote(cymbal, note);
    } catch (AnalysisImpossibleException exception) {
      throw new RuleViolationException("note_not_understood", exception.getMessage());
    } catch (RuntimeException exception) {
      log.warn("A note could not be read", exception);
      throw new RuleViolationException(
          "note_unreachable", analyst.name() + " could not be reached. Try again later");
    }
  }

  private static String words(Described cymbal) {
    return """
    Maker: %s
    Series: %s
    Model: %s
    Type: %s
    Diameter in inches: %s
    Condition: %s
    Kinds of damage: %d\
    """
        .formatted(
            known(cymbal.manufacturer()),
            known(cymbal.productLine()),
            known(cymbal.modelName()),
            known(cymbal.type()),
            known(cymbal.diameterInches()),
            known(cymbal.grade()),
            cymbal.defects());
  }

  private static Object known(Object value) {
    return value == null ? "not known" : value;
  }

  private static String or(String noted, String before) {
    String cleaned = Text.shortened(noted, LONGEST_NAME);
    return cleaned == null ? before : cleaned;
  }
}
