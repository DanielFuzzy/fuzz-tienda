package com.cymbalvault.sounds.domain;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** How far the sounds of a cymbal are. Always worked out, never set by hand. */
public enum Readiness {
  NO_RECORDINGS,
  /** Something required was never recorded, or everything recorded for it was rejected. */
  INCOMPLETE,
  /** There is something for everything required, but not all of it is approved. */
  NEEDS_REVIEW,
  READY;

  private static final Set<RecordingStatus> CANDIDATES =
      Set.of(RecordingStatus.QUEUED, RecordingStatus.PROCESSING, RecordingStatus.NEEDS_REVIEW);

  public static Readiness of(List<CategoryUse> uses, Collection<Recording> recordings) {
    if (recordings.isEmpty()) {
      return NO_RECORDINGS;
    }
    List<UUID> wanted =
        uses.stream()
            .filter(use -> use.active() && use.required())
            .map(use -> use.category().id())
            .toList();
    if (wanted.isEmpty()) {
      // Nothing is required of a type that the owner has not set up, so anything approved is
      // enough.
      return recordings.stream().anyMatch(Recording::live)
          ? READY
          : recordings.stream().anyMatch(each -> CANDIDATES.contains(each.status()))
              ? NEEDS_REVIEW
              : INCOMPLETE;
    }
    boolean approved = true;
    for (UUID category : wanted) {
      List<Recording> own =
          recordings.stream().filter(each -> each.categoryId().equals(category)).toList();
      if (own.stream().noneMatch(Recording::live)) {
        approved = false;
        if (own.stream().noneMatch(each -> CANDIDATES.contains(each.status()))) {
          return INCOMPLETE;
        }
      }
    }
    return approved ? READY : NEEDS_REVIEW;
  }
}
