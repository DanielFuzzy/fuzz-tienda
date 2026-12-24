package com.cymbalvault.acquisition.domain;

import com.cymbalvault.acquisition.api.AcquisitionCorrected;
import com.cymbalvault.acquisition.api.AcquisitionRecorded;
import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * How one cymbal came into the collection. A cymbal that left and came back has several. The
 * amounts are always the original ones.
 */
public final class Acquisition extends AggregateRoot {

  private final UUID id;
  private final UUID cymbalId;
  private final Instant recordedAt;
  private final long version;
  private AcquisitionDetails details;
  private Instant removedAt;

  /** For the repository. New ones come from {@link #record}. */
  public Acquisition(
      UUID id, UUID cymbalId, AcquisitionDetails details, Instant recordedAt, long version) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.details = details;
    this.recordedAt = recordedAt;
    this.version = version;
  }

  public static Acquisition record(UUID cymbalId, AcquisitionDetails details, Instant now) {
    Acquisition acquisition = new Acquisition(UUID.randomUUID(), cymbalId, details, now, 0);
    acquisition.raise(
        new AcquisitionRecorded(UUID.randomUUID(), now, acquisition.id, acquisition.cymbalId));
    return acquisition;
  }

  public void correct(AcquisitionDetails corrected, long expectedVersion, Instant now) {
    if (version != expectedVersion) {
      throw new ConflictException(
          "stale_version", "This acquisition was changed in the meantime. Reload it");
    }
    details = corrected;
    raise(new AcquisitionCorrected(UUID.randomUUID(), now, id, cymbalId));
  }

  /** For records made by mistake. The row and its evidence stay in the database. */
  public void remove(Instant now) {
    removedAt = now;
  }

  /** Whether a conversion was made from what the record says today. */
  public boolean matches(Conversion conversion) {
    return details.cost().total().filter(conversion.source()::equals).isPresent()
        && Objects.equals(details.acquiredOn(), conversion.acquiredOn());
  }

  public UUID id() {
    return id;
  }

  public UUID cymbalId() {
    return cymbalId;
  }

  public AcquisitionDetails details() {
    return details;
  }

  public Instant recordedAt() {
    return recordedAt;
  }

  public Instant removedAt() {
    return removedAt;
  }

  public long version() {
    return version;
  }
}
