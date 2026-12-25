package com.cymbalvault.studio.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.util.UUID;

/** The way of one photo towards a studio picture. The photo itself is never changed. */
public final class StudioPhoto {

  private final UUID id;
  private final UUID cymbalId;
  private final UUID sourceId;
  private final Instant createdAt;
  private final long version;

  private StudioStatus status;
  private StudioView view;
  private Measurements measurements;
  private String failure;

  /** For the repository. New ones come from {@link #start}. */
  public StudioPhoto(
      UUID id,
      UUID cymbalId,
      UUID sourceId,
      Instant createdAt,
      StudioStatus status,
      StudioView view,
      Measurements measurements,
      String failure,
      long version) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.sourceId = sourceId;
    this.createdAt = createdAt;
    this.status = status;
    this.view = view;
    this.measurements = measurements;
    this.failure = failure;
    this.version = version;
  }

  public static StudioPhoto start(UUID cymbalId, UUID sourceId, Instant now) {
    return new StudioPhoto(
        UUID.randomUUID(), cymbalId, sourceId, now, StudioStatus.ANALYZING, null, null, null, 0);
  }

  public void cutOut(Measurements measured) {
    requireStatus(StudioStatus.ANALYZING);
    if (measured.nothingFound()) {
      fail("No cymbal was found in this photo");
      return;
    }
    measurements = measured;
    view = measured.suggestedView();
    status = StudioStatus.NEEDS_REVIEW;
  }

  public void fail(String reason) {
    requireStatus(StudioStatus.ANALYZING);
    status = StudioStatus.FAILED;
    failure = reason;
  }

  public void retry() {
    requireStatus(StudioStatus.FAILED);
    status = StudioStatus.ANALYZING;
    failure = null;
  }

  /** Accepting again corrects the view. */
  public void accept(StudioView chosen) {
    if (status != StudioStatus.ACCEPTED) {
      requireStatus(StudioStatus.NEEDS_REVIEW);
    }
    if (chosen.whole() && !measurements.whole()) {
      throw new RuleViolationException(
          "studio_not_whole",
          "No complete rim was found, so this photo can only be used as a close-up");
    }
    if (!chosen.whole() && measurements.whole()) {
      throw new RuleViolationException(
          "studio_not_close", "This photo shows a whole cymbal and can't be used as a close-up");
    }
    view = chosen;
    status = StudioStatus.ACCEPTED;
  }

  /** The photo stays in the collection and can be tried again. */
  public void reject() {
    if (status == StudioStatus.ANALYZING) {
      throw new ConflictException("studio_busy", "This photo is still being cut out");
    }
    status = StudioStatus.REJECTED;
  }

  public void requireVersion(long expected) {
    if (version != expected) {
      throw changed();
    }
  }

  private void requireStatus(StudioStatus required) {
    if (status != required) {
      throw changed();
    }
  }

  private static ConflictException changed() {
    return new ConflictException(
        "stale_version", "This photo was changed in the meantime. Reload it");
  }

  public UUID id() {
    return id;
  }

  public UUID cymbalId() {
    return cymbalId;
  }

  public UUID sourceId() {
    return sourceId;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public StudioStatus status() {
    return status;
  }

  /** Before the review only a suggestion, or null. */
  public StudioView view() {
    return view;
  }

  /** Null until the photo has been cut out. */
  public Measurements measurements() {
    return measurements;
  }

  public String failure() {
    return failure;
  }

  public long version() {
    return version;
  }
}
