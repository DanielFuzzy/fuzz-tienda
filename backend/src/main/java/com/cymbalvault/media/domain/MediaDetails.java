package com.cymbalvault.media.domain;

import com.cymbalvault.shared.domain.Text;
import java.time.LocalDate;

/** What the owner says about a file. The last four describe how a recording was made. */
public record MediaDetails(
    String caption,
    LocalDate takenOn,
    String microphone,
    String distance,
    String room,
    String technique) {

  public static final MediaDetails NONE = new MediaDetails(null, null, null, null, null, null);

  public MediaDetails {
    caption = Text.optional(caption, "Caption", 500);
    microphone = Text.optional(microphone, "Microphone", 200);
    distance = Text.optional(distance, "Distance", 200);
    room = Text.optional(room, "Room", 200);
    technique = Text.optional(technique, "Technique", 200);
  }

  boolean describesRecording() {
    return microphone != null || distance != null || room != null || technique != null;
  }

  MediaDetails withTakenOn(LocalDate date) {
    return new MediaDetails(caption, date, microphone, distance, room, technique);
  }
}
