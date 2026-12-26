package com.cymbalvault.studio.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The way of one photo towards a studio picture. The photo itself is never changed. */
public final class StudioPhoto {

  /**
   * One finished picture and the versions of the look it was made with.
   *
   * @param id becomes the id of the picture in the collection once it is approved
   */
  public record Result(UUID id, UUID backgroundId, Optional<UUID> logoId) {}

  private final UUID id;
  private final UUID cymbalId;
  private final UUID sourceId;
  private final Instant createdAt;
  private final long version;

  private StudioStatus status;
  private StudioView view;
  private Measurements measurements;
  private String failure;
  private Result result;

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
      Result result,
      long version) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.sourceId = sourceId;
    this.createdAt = createdAt;
    this.status = status;
    this.view = view;
    this.measurements = measurements;
    this.failure = failure;
    this.result = result;
    this.version = version;
  }

  public static StudioPhoto start(UUID cymbalId, UUID sourceId, Instant now) {
    return new StudioPhoto(
        UUID.randomUUID(),
        cymbalId,
        sourceId,
        now,
        StudioStatus.ANALYZING,
        null,
        null,
        null,
        null,
        0);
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

  /** Accepting again corrects the view, and the picture has to be made again. */
  public void accept(StudioView chosen) {
    requireStatus(
        StudioStatus.NEEDS_REVIEW,
        StudioStatus.ACCEPTED,
        StudioStatus.COMPOSED,
        StudioStatus.READY);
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
    failure = null;
    result = null;
  }

  /** Also makes it again, for example after the background has changed. */
  public void compose(Look look) {
    requireStatus(StudioStatus.ACCEPTED, StudioStatus.COMPOSED, StudioStatus.READY);
    LookEntry background =
        look.backgroundFor(view)
            .orElseThrow(
                () -> new RuleViolationException("studio_no_background", "Add a background first"));
    result =
        new Result(UUID.randomUUID(), background.id(), look.part(LookPart.LOGO).map(LookEntry::id));
    status = StudioStatus.COMPOSING;
    failure = null;
  }

  public void composed() {
    requireStatus(StudioStatus.COMPOSING);
    status = StudioStatus.COMPOSED;
  }

  /** The cut-out is still good, so only the last step has to be repeated. */
  public void failComposing(String reason) {
    requireStatus(StudioStatus.COMPOSING);
    status = StudioStatus.ACCEPTED;
    failure = reason;
    result = null;
  }

  public void approve() {
    requireStatus(StudioStatus.COMPOSED);
    status = StudioStatus.READY;
  }

  /** The photo stays in the collection and can be tried again. */
  public void reject() {
    if (status == StudioStatus.ANALYZING) {
      throw new ConflictException("studio_busy", "This photo is still being cut out");
    }
    if (status == StudioStatus.COMPOSING) {
      throw new ConflictException("studio_busy", "The picture is still being made");
    }
    status = StudioStatus.REJECTED;
  }

  /** Whether the owner has confirmed that it shows the front or the back of the whole cymbal. */
  public boolean showsASide() {
    return (view == StudioView.FRONT || view == StudioView.BACK)
        && List.of(
                StudioStatus.ACCEPTED,
                StudioStatus.COMPOSING,
                StudioStatus.COMPOSED,
                StudioStatus.READY)
            .contains(status);
  }

  public void requireVersion(long expected) {
    if (version != expected) {
      throw changed();
    }
  }

  private void requireStatus(StudioStatus... allowed) {
    if (!List.of(allowed).contains(status)) {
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

  /** Null until a picture has been asked for. */
  public Result result() {
    return result;
  }

  public long version() {
    return version;
  }
}
