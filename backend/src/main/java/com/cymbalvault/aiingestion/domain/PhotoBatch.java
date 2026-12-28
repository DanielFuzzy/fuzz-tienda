package com.cymbalvault.aiingestion.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Photos of several cymbals that arrived together. The analyst may suggest which of them belong
 * together, but only the owner decides it. After that every group goes its own way as a draft.
 */
public final class PhotoBatch {

  public static final int MAX_CYMBALS = 24;
  public static final int MAX_PHOTOS = 80;
  public static final int MAX_PHOTOS_OF_ONE = 12;

  private final UUID id;
  private final Instant createdAt;
  private final long version;

  private BatchStatus status;
  private boolean automatic;
  private OwnerLanguage language;
  private String note;
  private String failure;
  private String groupedBy;
  private List<PhotoGroup> groups;

  /** For the repository. New batches come from {@link #start}. */
  public PhotoBatch(
      UUID id,
      BatchStatus status,
      boolean automatic,
      OwnerLanguage language,
      String note,
      String failure,
      String groupedBy,
      List<PhotoGroup> groups,
      Instant createdAt,
      long version) {
    this.id = id;
    this.status = status;
    this.automatic = automatic;
    this.language = language;
    this.note = note;
    this.failure = failure;
    this.groupedBy = groupedBy;
    this.groups = List.copyOf(groups);
    this.createdAt = createdAt;
    this.version = version;
  }

  public static PhotoBatch start(Instant now) {
    return new PhotoBatch(
        UUID.randomUUID(),
        BatchStatus.COLLECTING,
        false,
        OwnerLanguage.ENGLISH,
        null,
        null,
        null,
        List.of(),
        now,
        0);
  }

  public void requireCollecting() {
    if (status == BatchStatus.GROUPING) {
      throw new ConflictException("grouping_running", "Wait until the photos are sorted");
    }
    if (status != BatchStatus.COLLECTING) {
      throw new ConflictException("batch_sorted", "The photos of this batch are already sorted");
    }
  }

  /** What the owner says about all of these photos. Null or blank for nothing. */
  public void describe(String remark) {
    requireCollecting();
    note = Text.optional(remark, "Note", 4_000);
  }

  public void startGrouping(OwnerLanguage answerIn) {
    requireCollecting();
    status = BatchStatus.GROUPING;
    language = answerIn;
    failure = null;
  }

  /** The groups are taken over as they are found, see {@link #accept}. */
  public void startScan(OwnerLanguage answerIn) {
    startGrouping(answerIn);
    automatic = true;
  }

  /** Replaces what was there. The owner asked for it. */
  public void suggest(List<PhotoGroup> found, String analyst) {
    requireGrouping();
    groups = List.copyOf(found);
    groupedBy = analyst;
    status = BatchStatus.COLLECTING;
  }

  public void failGrouping(String reason) {
    requireGrouping();
    failure = reason;
    status = BatchStatus.COLLECTING;
    automatic = false;
  }

  /**
   * Takes over suggested groups without asking. Photos that belong to none stay with the batch, so
   * that the owner can decide about them.
   */
  public void accept() {
    requireCollecting();
    if (groups.isEmpty()) {
      throw new RuleViolationException("no_groups", "Sort the photos into cymbals first");
    }
    status = BatchStatus.SORTED;
  }

  /** The owner sorts the photos. They may still be incomplete. */
  public void arrange(List<PhotoGroup> arranged) {
    requireCollecting();
    if (arranged.size() > MAX_CYMBALS) {
      throw new RuleViolationException(
          "too_many_cymbals", "Register at most " + MAX_CYMBALS + " cymbals at once");
    }
    Set<UUID> seen = new HashSet<>();
    Set<UUID> ids = new HashSet<>();
    for (PhotoGroup group : arranged) {
      if (!ids.add(group.id()) || !group.photos().stream().allMatch(seen::add)) {
        throw new RuleViolationException(
            "photo_used_twice", "A photo can belong to one cymbal only");
      }
      if (group.photos().size() > MAX_PHOTOS_OF_ONE) {
        throw new RuleViolationException(
            "too_many_photos",
            "Use at most " + MAX_PHOTOS_OF_ONE + " photos for one cymbal. More can follow later");
      }
    }
    groups = List.copyOf(arranged);
  }

  /** From now on every group is a cymbal. All photos must have found their place. */
  public void confirmGroups(Collection<UUID> photos) {
    requireCollecting();
    // Photos may have been removed since they were sorted.
    groups =
        groups.stream()
            .map(each ->
                new PhotoGroup(
                    each.id(),
                    each.photos().stream().filter(photos::contains).toList(),
                    each.confidence(),
                    each.evidence()))
            .filter(each -> !each.photos().isEmpty())
            .toList();
    if (groups.isEmpty()) {
      throw new RuleViolationException("no_groups", "Sort the photos into cymbals first");
    }
    if (groups.stream().mapToInt(each -> each.photos().size()).sum() < photos.size()) {
      throw new RuleViolationException(
          "photos_left", "Some photos belong to no cymbal yet. Sort them or remove them");
    }
    status = BatchStatus.SORTED;
  }

  /** Every draft has found its end. */
  public void finish() {
    if (status == BatchStatus.SORTED) {
      status = BatchStatus.FINISHED;
    }
  }

  public void discard() {
    requireUnfinished();
    status = BatchStatus.DISCARDED;
  }

  public void requireSorted() {
    if (status == BatchStatus.COLLECTING || status == BatchStatus.GROUPING) {
      throw new ConflictException("batch_not_sorted", "Confirm the groups of photos first");
    }
    requireUnfinished();
  }

  private void requireUnfinished() {
    if (status == BatchStatus.FINISHED || status == BatchStatus.DISCARDED) {
      throw new ConflictException("batch_finished", "This batch is already finished");
    }
  }

  private void requireGrouping() {
    if (status != BatchStatus.GROUPING) {
      throw new ConflictException("grouping_not_running", "The photos are not being sorted");
    }
  }

  public UUID id() {
    return id;
  }

  public BatchStatus status() {
    return status;
  }

  public boolean isAutomatic() {
    return automatic;
  }

  public OwnerLanguage language() {
    return language;
  }

  /** What the owner said about all of the photos, or null. */
  public String note() {
    return note;
  }

  public String failure() {
    return failure;
  }

  /** Who suggested the groups, or null. */
  public String groupedBy() {
    return groupedBy;
  }

  public List<PhotoGroup> groups() {
    return groups;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public long version() {
    return version;
  }
}
