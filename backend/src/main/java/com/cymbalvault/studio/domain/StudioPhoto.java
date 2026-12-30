package com.cymbalvault.studio.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.domain.Measurements.Extent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The way of one photo towards a studio picture. The photo itself is never changed. */
public final class StudioPhoto {

  private final UUID id;
  private final UUID cymbalId;
  private final UUID sourceId;
  private final Instant createdAt;
  private final long version;

  private boolean automatic;
  private StudioStatus status;
  private Profile profile;
  private StudioView view;
  private Measurements measurements;
  private String failure;
  private UUID resultId;

  /** For the repository. New ones come from {@link #start}. */
  public StudioPhoto(
      UUID id,
      UUID cymbalId,
      UUID sourceId,
      Instant createdAt,
      boolean automatic,
      StudioStatus status,
      Profile profile,
      StudioView view,
      Measurements measurements,
      String failure,
      UUID resultId,
      long version) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.sourceId = sourceId;
    this.createdAt = createdAt;
    this.automatic = automatic;
    this.status = status;
    this.profile = profile;
    this.view = view;
    this.measurements = measurements;
    this.failure = failure;
    this.resultId = resultId;
    this.version = version;
  }

  public static StudioPhoto start(UUID cymbalId, UUID sourceId, boolean pair, Instant now) {
    return start(cymbalId, sourceId, pair, false, now);
  }

  /** For the main photo of a cymbal, which the owner didn't have to choose. */
  public static StudioPhoto startAutomatically(UUID cymbalId, UUID sourceId, Instant now) {
    return start(cymbalId, sourceId, false, true, now);
  }

  private static StudioPhoto start(
      UUID cymbalId, UUID sourceId, boolean pair, boolean automatic, Instant now) {
    return new StudioPhoto(
        UUID.randomUUID(),
        cymbalId,
        sourceId,
        now,
        automatic,
        StudioStatus.ANALYZING,
        pair ? Profile.HI_HAT_PAIR_OVERLAPPED : Profile.SINGLE_CYMBAL,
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
    if (!measured.whole()) {
      profile = Profile.DETAIL;
    }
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

  /**
   * Takes the main photo of a cymbal as its front without a review, but only when its outline is
   * beyond doubt. Otherwise it waits for the owner like any other.
   *
   * @return whether it was accepted
   */
  public boolean acceptByItself() {
    if (!automatic || status != StudioStatus.NEEDS_REVIEW || !measurements.clearlyRound()) {
      return false;
    }
    accept(StudioView.FRONT);
    automatic = true;
    return true;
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
    automatic = false;
    status = StudioStatus.ACCEPTED;
    failure = null;
    resultId = null;
  }

  /**
   * What a background has to hold.
   *
   * @param diameterInches null when it is unknown
   */
  public Subject subject(BigDecimal diameterInches) {
    Extent extent = measurements.extent();
    boolean measured = extent != null && extent.rimDiameter() != null;
    return new Subject(
        profile,
        view,
        diameterInches,
        measured ? extent.width() / extent.rimDiameter() : 1,
        measured ? extent.height() / extent.rimDiameter() : 1);
  }

  /** Pictures are only made of photos whose cut-out the owner has accepted. */
  public void requireReviewed() {
    requireStatus(StudioStatus.ACCEPTED, StudioStatus.COMPOSED, StudioStatus.READY);
  }

  /** Makes a picture, another one, or one of the earlier ones again. */
  public void compose(Composition composition) {
    requireReviewed();
    if (!composition.photoId().equals(id)) {
      throw new IllegalArgumentException("This picture was made from another photo");
    }
    resultId = composition.id();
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
    resultId = null;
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

  /** Its source looks different now, so the outline doesn't fit any more. Ends all work on it. */
  public void outdate() {
    status = StudioStatus.REJECTED;
  }

  /** Whether the outline and what the photo shows have been confirmed. */
  public boolean accepted() {
    return view != null
        && List.of(
                StudioStatus.ACCEPTED,
                StudioStatus.COMPOSING,
                StudioStatus.COMPOSED,
                StudioStatus.READY)
            .contains(status);
  }

  /** Two cymbals have no single angle, and the back is never played. */
  public boolean canBeMeasured() {
    return profile == Profile.SINGLE_CYMBAL
        && (view == StudioView.FRONT || view == StudioView.ISOMETRIC);
  }

  /** Whether the owner has confirmed that it shows the front or the back of one whole cymbal. */
  public boolean showsASide() {
    return profile == Profile.SINGLE_CYMBAL
        && (view == StudioView.FRONT || view == StudioView.BACK)
        && accepted();
  }

  public boolean showsTheFront() {
    return showsASide() && view == StudioView.FRONT;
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

  /** Nobody has looked at it yet. A decision of the owner ends that. */
  public boolean automatic() {
    return automatic;
  }

  public StudioStatus status() {
    return status;
  }

  /** Close-ups are recognised while cutting out. The owner says beforehand if it is a pair. */
  public Profile profile() {
    return profile;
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

  /** The composition that counts at the moment. Null until a picture has been asked for. */
  public UUID resultId() {
    return resultId;
  }

  public long version() {
    return version;
  }
}
