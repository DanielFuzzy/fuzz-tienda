package com.cymbalvault.collection.domain;

import com.cymbalvault.collection.api.ConditionAssessed;
import com.cymbalvault.collection.api.CymbalArchived;
import com.cymbalvault.collection.api.CymbalDetailsUpdated;
import com.cymbalvault.collection.api.CymbalRegistered;
import com.cymbalvault.collection.api.CymbalRestored;
import com.cymbalvault.collection.api.CymbalWeightRecorded;
import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One real, physical cymbal. Two cymbals of the same model are two assets. The identity is
 * permanent: a cymbal that leaves the collection is archived, never deleted.
 */
public final class CymbalAsset extends AggregateRoot {

  private final UUID id;
  private final Instant registeredAt;
  private final Long version;
  private CymbalDetails details;
  private ArchiveReason archiveReason;
  private Instant archivedAt;

  private CymbalAsset(
      UUID id,
      CymbalDetails details,
      Instant registeredAt,
      ArchiveReason archiveReason,
      Instant archivedAt,
      Long version) {
    this.id = id;
    this.details = details;
    this.registeredAt = registeredAt;
    this.archiveReason = archiveReason;
    this.archivedAt = archivedAt;
    this.version = version;
  }

  public static CymbalAsset register(CymbalDetails details, Instant now) {
    CymbalAsset cymbal = new CymbalAsset(UUID.randomUUID(), details, now, null, null, null);
    cymbal.raise(new CymbalRegistered(UUID.randomUUID(), now, cymbal.id, details.modelId()));
    return cymbal;
  }

  /** Rebuilds a stored cymbal without raising events. */
  public static CymbalAsset reconstitute(
      UUID id,
      CymbalDetails details,
      Instant registeredAt,
      ArchiveReason archiveReason,
      Instant archivedAt,
      long version) {
    return new CymbalAsset(id, details, registeredAt, archiveReason, archivedAt, version);
  }

  /** Rejects a change based on an outdated copy of this cymbal. */
  public void requireVersion(long expected) {
    if (version == null || version != expected) {
      throw new ConflictException(
          "stale_version", "This cymbal was changed in the meantime. Reload it and try again");
    }
  }

  public void updateDetails(CymbalDetails newDetails, Instant now) {
    requireInCollection();
    if (newDetails.equals(details)) {
      return;
    }
    CymbalSpecification before = details.specification();
    details = newDetails;
    raise(new CymbalDetailsUpdated(UUID.randomUUID(), now, id));
    CymbalSpecification after = details.specification();
    if (!Objects.equals(before.weightGrams(), after.weightGrams())
        || before.weightSource() != after.weightSource()) {
      raise(
          new CymbalWeightRecorded(
              UUID.randomUUID(),
              now,
              id,
              after.weightGrams(),
              after.weightSource() == WeightSource.MEASURED));
    }
  }

  /** Both are null when the weight turns out to be unknown. */
  public void recordWeight(Integer grams, WeightSource source, Instant now) {
    updateDetails(
        new CymbalDetails(
            details.modelId(),
            details.nickname(),
            details.serialNumber(),
            details.specification().withWeight(grams, source),
            details.notes()),
        now);
  }

  /** Accepts what the cymbal probably weighs. A measurement is never replaced by that. */
  public void adoptEstimatedWeight(int grams, Instant now) {
    if (details.specification().weightSource() == WeightSource.MEASURED) {
      throw new RuleViolationException(
          "weight_already_measured",
          "This cymbal has been weighed. An estimate can't replace that");
    }
    recordWeight(grams, WeightSource.ESTIMATED, now);
  }

  public ConditionAssessment assessCondition(
      LocalDate assessedOn, ConditionGrade grade, List<Defect> defects, String notes, Instant now) {
    requireInCollection();
    ConditionAssessment assessment =
        new ConditionAssessment(UUID.randomUUID(), id, assessedOn, grade, defects, notes, now);
    // "Today" depends on where the owner is, so accept the latest date in use anywhere on Earth.
    if (assessedOn.isAfter(LocalDate.ofInstant(now, ZoneOffset.ofHours(14)))) {
      throw new RuleViolationException(
          "assessment_in_future", "The assessment date cannot be in the future");
    }
    raise(new ConditionAssessed(UUID.randomUUID(), now, id, assessment.id(), grade.name()));
    return assessment;
  }

  public void archive(ArchiveReason reason, Instant now) {
    requireInCollection();
    if (reason == null) {
      throw new RuleViolationException("archive_reason_required", "Archive reason is required");
    }
    archiveReason = reason;
    archivedAt = now;
    raise(new CymbalArchived(UUID.randomUUID(), now, id, reason.name()));
  }

  public void restore(Instant now) {
    if (status() != CymbalStatus.ARCHIVED) {
      throw new RuleViolationException("cymbal_not_archived", "This cymbal is not archived");
    }
    archiveReason = null;
    archivedAt = null;
    raise(new CymbalRestored(UUID.randomUUID(), now, id));
  }

  private void requireInCollection() {
    if (status() == CymbalStatus.ARCHIVED) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before making changes");
    }
  }

  public CymbalStatus status() {
    return archiveReason == null ? CymbalStatus.IN_COLLECTION : CymbalStatus.ARCHIVED;
  }

  public UUID id() {
    return id;
  }

  public CymbalDetails details() {
    return details;
  }

  public Instant registeredAt() {
    return registeredAt;
  }

  public ArchiveReason archiveReason() {
    return archiveReason;
  }

  public Instant archivedAt() {
    return archivedAt;
  }

  /** Null until the cymbal has been stored once. */
  public Long version() {
    return version;
  }
}
