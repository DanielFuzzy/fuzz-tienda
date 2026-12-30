package com.cymbalvault.studio.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.domain.Shot.Made;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Pictures of one physical cymbal in one room. Making pictures never shows anything to visitors:
 * the owner approves each one, and then puts the approved ones on show. Until then, visitors keep
 * seeing what they saw before.
 */
public final class Photoshoot {

  private static final Set<ShotStatus> DECIDABLE =
      Set.of(ShotStatus.REVIEW, ShotStatus.APPROVED, ShotStatus.SUPERSEDED, ShotStatus.REJECTED);

  private final UUID id;
  private final UUID cymbalId;
  private final ShootStyle style;
  private final Instant createdAt;
  private final String createdBy;
  private final long version;
  private final List<Shot> shots;

  private UUID sceneId;
  private Stand stand;
  private ShootStatus status;
  private String failure;
  private Instant approvedAt;
  private String approvedBy;

  /** For the repository. New ones come from {@link #plan}. */
  public Photoshoot(
      UUID id,
      UUID cymbalId,
      ShootStyle style,
      UUID sceneId,
      Stand stand,
      ShootStatus status,
      String failure,
      Instant createdAt,
      String createdBy,
      Instant approvedAt,
      String approvedBy,
      List<Shot> shots,
      long version) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.style = style;
    this.sceneId = sceneId;
    this.stand = stand;
    this.status = status;
    this.failure = failure;
    this.createdAt = createdAt;
    this.createdBy = createdBy;
    this.approvedAt = approvedAt;
    this.approvedBy = approvedBy;
    this.shots = new ArrayList<>(shots);
    this.version = version;
  }

  public static Photoshoot plan(
      UUID cymbalId,
      ShootStyle style,
      Stand stand,
      Map<ShotRole, UUID> photos,
      String by,
      Instant now) {
    if (photos.isEmpty()) {
      throw new RuleViolationException(
          "shoot_without_photos", "Cut out and accept at least one photo of this cymbal first");
    }
    List<Shot> shots =
        Arrays.stream(ShotRole.values())
            .map(role -> Shot.planned(role, photos.get(role), now))
            .toList();
    return new Photoshoot(
        UUID.randomUUID(),
        cymbalId,
        style,
        null,
        stand,
        ShootStatus.DRAFT,
        null,
        now,
        by,
        null,
        null,
        shots,
        0);
  }

  /** The owner corrects what is made of which photo. Null leaves a picture out. */
  public void replan(Map<ShotRole, UUID> photos, Stand chosen, Instant now) {
    require(ShootStatus.DRAFT);
    shots.replaceAll(shot -> {
      Shot planned = Shot.planned(shot.role(), photos.get(shot.role()), now);
      return new Shot(
          shot.id(),
          shot.role(),
          1,
          planned.photoId(),
          planned.status(),
          null,
          null,
          shot.createdAt(),
          null,
          null,
          false);
    });
    if (shots.stream().allMatch(shot -> shot.photoId() == null)) {
      throw new RuleViolationException("shoot_empty", "Choose at least one photo");
    }
    stand = chosen;
  }

  /**
   * @param scene an existing room, or a new id for one that has to be painted first
   */
  public void start(UUID scene) {
    require(ShootStatus.DRAFT, ShootStatus.FAILED);
    sceneId = scene;
    failure = null;
    status = ShootStatus.QUEUED;
  }

  /** The room is there. Returns what has to be made now. */
  public List<Shot> sceneReady() {
    require(ShootStatus.QUEUED);
    List<Shot> wanted = new ArrayList<>();
    shots.replaceAll(shot -> {
      if (shot.status() != ShotStatus.PLANNED && shot.status() != ShotStatus.FAILED) {
        return shot;
      }
      Shot started = shot.in(ShotStatus.GENERATING, null);
      wanted.add(started);
      return started;
    });
    status = ShootStatus.GENERATING;
    return wanted;
  }

  /** Without a room there are no pictures. Everything else stays and can be tried again. */
  public void fail(String reason) {
    require(ShootStatus.QUEUED);
    status = ShootStatus.FAILED;
    failure = reason;
  }

  public void finished(UUID shotId, Made made) {
    replace(shotId, shot -> shot.finished(made));
    settle();
  }

  public void failed(UUID shotId, String reason) {
    replace(shotId, shot -> shot.in(ShotStatus.FAILED, reason));
    settle();
  }

  /** Another version. What was made or approved before stays. */
  public Shot again(ShotRole role, UUID photoId, Instant now) {
    if (sceneId == null || status == ShootStatus.CANCELLED || status == ShootStatus.QUEUED) {
      throw changed();
    }
    Shot latest = latest(role);
    if (latest.status() == ShotStatus.GENERATING) {
      throw new ConflictException("studio_busy", "The picture is still being made");
    }
    UUID photo = photoId == null ? latest.photoId() : photoId;
    if (photo == null) {
      throw new RuleViolationException("shot_without_photo", "Choose the photo to make it from");
    }
    Shot next = latest.next(photo, now);
    shots.add(next);
    settle();
    return next;
  }

  /** One picture for each role. The one approved before gives way, but stays available. */
  public void approve(UUID shotId, String by, Instant now) {
    Shot chosen = decidable(shotId);
    shots.replaceAll(shot ->
        shot.role() == chosen.role()
                && shot.status() == ShotStatus.APPROVED
                && !shot.id().equals(shotId)
            // Visitors keep seeing it until the photoshoot is put on show again.
            ? shot.in(ShotStatus.SUPERSEDED, null)
            : shot);
    replace(shotId, shot -> shot.decided(ShotStatus.APPROVED, by, now));
    settle();
  }

  /** Visitors stop seeing it at once. */
  public void reject(UUID shotId, String by, Instant now) {
    decidable(shotId);
    replace(shotId, shot -> shot.decided(ShotStatus.REJECTED, by, now));
    settle();
  }

  /** Puts exactly the approved pictures on show. The caller hides those of other photoshoots. */
  public void publish(String by, Instant now) {
    if (shots.stream().anyMatch(shot -> shot.status() == ShotStatus.GENERATING)) {
      throw new ConflictException("studio_busy", "Some pictures are still being made");
    }
    if (shots.stream().noneMatch(shot -> shot.status() == ShotStatus.APPROVED)) {
      throw new RuleViolationException("shoot_not_approved", "Approve at least one picture first");
    }
    shots.replaceAll(shot -> shot.shown(shot.status() == ShotStatus.APPROVED));
    status = ShootStatus.APPROVED;
    approvedAt = now;
    approvedBy = by;
  }

  /** Visitors see the pictures that were there before any photoshoot. */
  public void withdraw() {
    shots.replaceAll(shot -> shot.shown(false));
    settle();
  }

  public void cancel() {
    require(ShootStatus.DRAFT, ShootStatus.QUEUED, ShootStatus.GENERATING, ShootStatus.FAILED);
    shots.replaceAll(shot ->
        shot.status() == ShotStatus.GENERATING ? shot.in(ShotStatus.FAILED, "Cancelled") : shot);
    status = ShootStatus.CANCELLED;
  }

  public Optional<Shot> shot(UUID shotId) {
    return shots.stream().filter(shot -> shot.id().equals(shotId)).findFirst();
  }

  public boolean live() {
    return shots.stream().anyMatch(Shot::published);
  }

  private Shot latest(ShotRole role) {
    return shots.stream()
        .filter(shot -> shot.role() == role)
        .max(Comparator.comparingInt(Shot::number))
        .orElseThrow();
  }

  private void settle() {
    if (status == ShootStatus.CANCELLED) {
      return;
    }
    boolean approved = shots.stream().anyMatch(shot -> shot.status() == ShotStatus.APPROVED);
    boolean same =
        shots.stream().allMatch(shot -> shot.published() == (shot.status() == ShotStatus.APPROVED));
    if (shots.stream().anyMatch(shot -> shot.status() == ShotStatus.GENERATING)) {
      status = ShootStatus.GENERATING;
    } else if (approved) {
      status = same ? ShootStatus.APPROVED : ShootStatus.PARTIALLY_APPROVED;
    } else if (shots.stream().anyMatch(shot -> shot.made() != null)) {
      status = ShootStatus.REVIEW;
    } else {
      status = ShootStatus.FAILED;
    }
  }

  private Shot decidable(UUID shotId) {
    return shot(shotId)
        .map(shot -> {
          if (!DECIDABLE.contains(shot.status()) || shot.made() == null) {
            throw changed();
          }
          return shot;
        })
        .orElseThrow(() -> new NotFoundException("shot_not_found", "Picture not found"));
  }

  private void replace(UUID shotId, UnaryOperator<Shot> change) {
    shots.replaceAll(shot -> shot.id().equals(shotId) ? change.apply(shot) : shot);
  }

  public void requireVersion(long expected) {
    if (version != expected) {
      throw changed();
    }
  }

  private void require(ShootStatus... allowed) {
    if (!List.of(allowed).contains(status)) {
      throw changed();
    }
  }

  private static ConflictException changed() {
    return new ConflictException(
        "stale_version", "This photoshoot was changed in the meantime. Reload it");
  }

  public UUID id() {
    return id;
  }

  public UUID cymbalId() {
    return cymbalId;
  }

  public ShootStyle style() {
    return style;
  }

  /** Null for a draft. */
  public UUID sceneId() {
    return sceneId;
  }

  public Stand stand() {
    return stand;
  }

  public ShootStatus status() {
    return status;
  }

  public String failure() {
    return failure;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public String createdBy() {
    return createdBy;
  }

  /** When it was last put on show, or null. */
  public Instant approvedAt() {
    return approvedAt;
  }

  public String approvedBy() {
    return approvedBy;
  }

  /** Every version of every picture. */
  public List<Shot> shots() {
    return List.copyOf(shots);
  }

  public long version() {
    return version;
  }
}
