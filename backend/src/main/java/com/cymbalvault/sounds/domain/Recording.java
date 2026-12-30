package com.cymbalvault.sounds.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import com.cymbalvault.sounds.domain.Take.Result;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One recording of one physical cymbal. Visitors hear the version that the owner approved, and
 * nothing else. Preparing it again never touches that one.
 */
public final class Recording {

  /** Shorter pieces are clicks. */
  private static final double SHORTEST = 0.1;

  public enum CaptureMethod {
    BROWSER_MICROPHONE,
    UPLOAD
  }

  /**
   * What the owner says about how it was made. Never guessed: null means unknown.
   *
   * @param deviceLabel what the browser called the input
   */
  public record Origin(
      CaptureMethod method,
      String deviceLabel,
      String microphone,
      String audioInterface,
      String notes) {

    public Origin {
      deviceLabel = Text.optional(deviceLabel, "Input", 200);
      microphone = Text.optional(microphone, "Microphone", 120);
      audioInterface = Text.optional(audioInterface, "Audio interface", 120);
      notes = Text.optional(notes, "Notes", 2000);
    }
  }

  /**
   * What the file says about itself.
   *
   * @param bitDepth null for formats that have none, such as MP3 and Opus
   */
  public record Facts(
      String codec, Integer sampleRate, Integer bitDepth, Integer channels, Double seconds) {}

  private final UUID id;
  private final UUID cymbalId;
  private final UUID mediaId;
  private final Instant createdAt;
  private final String createdBy;
  private final long version;
  private final List<Take> takes;

  private UUID categoryId;
  private RecordingStatus status;
  private String failure;
  private Origin origin;
  private Facts facts;
  private Instant decidedAt;
  private String decidedBy;
  private UUID approvedTake;

  /** For the repository. New ones come from {@link #of}. */
  public Recording(
      UUID id,
      UUID cymbalId,
      UUID categoryId,
      UUID mediaId,
      RecordingStatus status,
      String failure,
      Origin origin,
      Facts facts,
      Instant createdAt,
      String createdBy,
      Instant decidedAt,
      String decidedBy,
      UUID approvedTake,
      List<Take> takes,
      long version) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.categoryId = categoryId;
    this.mediaId = mediaId;
    this.status = status;
    this.failure = failure;
    this.origin = origin;
    this.facts = facts;
    this.createdAt = createdAt;
    this.createdBy = createdBy;
    this.decidedAt = decidedAt;
    this.decidedBy = decidedBy;
    this.approvedTake = approvedTake;
    this.takes = new ArrayList<>(takes);
    this.version = version;
  }

  public static Recording of(
      UUID cymbalId, UUID categoryId, UUID mediaId, Origin origin, String by, Instant now) {
    Recording recording =
        new Recording(
            UUID.randomUUID(),
            cymbalId,
            categoryId,
            mediaId,
            RecordingStatus.QUEUED,
            null,
            origin,
            null,
            now,
            by,
            null,
            null,
            null,
            List.of(),
            0);
    recording.takes.add(new Take(UUID.randomUUID(), 1, now, null, null, null));
    return recording;
  }

  /**
   * Another version. The one that is public stays public until this one is approved.
   *
   * @param from where to start in the original, or null to let the app find it
   */
  public void again(Double from, Double to, Instant now) {
    if (busy()) {
      throw new ConflictException("sound_busy", "This recording is still being prepared");
    }
    double start = from == null ? 0 : from;
    double end = to == null ? Double.MAX_VALUE : to;
    double length = facts == null || facts.seconds() == null ? Double.MAX_VALUE : facts.seconds();
    if (!(start >= 0) || !(end - start >= SHORTEST) || start > length - SHORTEST) {
      throw new RuleViolationException(
          "trim_invalid", "The end must come after the start, and both inside the recording");
    }
    takes.add(new Take(UUID.randomUUID(), takes.size() + 1, now, from, to, null));
    status = RecordingStatus.QUEUED;
    failure = null;
  }

  public boolean busy() {
    return status == RecordingStatus.QUEUED || status == RecordingStatus.PROCESSING;
  }

  /** Again after a crash is fine. */
  public void begin() {
    requireBusy();
    status = RecordingStatus.PROCESSING;
  }

  public void finished(Facts found, Result made) {
    requireBusy();
    facts = found;
    takes.set(takes.size() - 1, latest().finished(made));
    status = RecordingStatus.NEEDS_REVIEW;
  }

  public void fail(String reason) {
    requireBusy();
    status = RecordingStatus.FAILED;
    failure = reason;
  }

  /** The caller takes the earlier recording of the same category off the page. */
  public void approve(UUID takeId, String by, Instant now) {
    Take take =
        takes.stream()
            .filter(each -> each.id().equals(takeId) && each.result() != null)
            .findFirst()
            .orElseThrow(Recording::changed);
    if (busy()) {
      throw new ConflictException("sound_busy", "This recording is still being prepared");
    }
    approvedTake = take.id();
    status = RecordingStatus.APPROVED;
    failure = null;
    decide(by, now);
  }

  /**
   * Of a new version, or of the recording itself when there is no other version that is public.
   * Visitors stop hearing what was rejected at once.
   */
  public void reject(String by, Instant now) {
    if (busy()) {
      throw new ConflictException("sound_busy", "This recording is still being prepared");
    }
    boolean onlyTheNewOne = approvedTake != null && status != RecordingStatus.APPROVED;
    if (onlyTheNewOne) {
      status = RecordingStatus.APPROVED;
    } else {
      approvedTake = null;
      status = RecordingStatus.REJECTED;
    }
    failure = null;
    decide(by, now);
  }

  /** Gives way to another recording of the same category. It can be approved again. */
  public void supersede() {
    approvedTake = null;
    if (!busy()) {
      status = RecordingStatus.SUPERSEDED;
    }
  }

  public void describe(UUID category, Origin said) {
    if (!category.equals(categoryId) && approvedTake != null) {
      throw new RuleViolationException(
          "sound_public", "Reject this recording before moving it to another category");
    }
    categoryId = category;
    // How it got here is a fact, and so is the name the browser gave.
    origin =
        new Origin(
            origin.method(),
            origin.deviceLabel(),
            said.microphone(),
            said.audioInterface(),
            said.notes());
  }

  private void decide(String by, Instant now) {
    decidedBy = by;
    decidedAt = now;
  }

  private void requireBusy() {
    if (!busy()) {
      throw changed();
    }
  }

  public void requireVersion(long expected) {
    if (version != expected) {
      throw changed();
    }
  }

  private static ConflictException changed() {
    return new ConflictException(
        "stale_version", "This recording was changed in the meantime. Reload it");
  }

  /** Whether visitors can hear it. */
  public boolean live() {
    return approvedTake != null;
  }

  public Optional<Take> approved() {
    return takes.stream().filter(each -> each.id().equals(approvedTake)).findFirst();
  }

  public Take latest() {
    return takes.getLast();
  }

  public UUID id() {
    return id;
  }

  public UUID cymbalId() {
    return cymbalId;
  }

  public UUID categoryId() {
    return categoryId;
  }

  public UUID mediaId() {
    return mediaId;
  }

  public RecordingStatus status() {
    return status;
  }

  public String failure() {
    return failure;
  }

  public Origin origin() {
    return origin;
  }

  /** Null until the file has been read. */
  public Facts facts() {
    return facts;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public String createdBy() {
    return createdBy;
  }

  public Instant decidedAt() {
    return decidedAt;
  }

  public String decidedBy() {
    return decidedBy;
  }

  public UUID approvedTake() {
    return approvedTake;
  }

  public List<Take> takes() {
    return List.copyOf(takes);
  }

  public long version() {
    return version;
  }
}
