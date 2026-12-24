package com.cymbalvault.identity.domain;

import com.cymbalvault.identity.api.QrLabelAssigned;
import com.cymbalvault.identity.api.QrLabelRegistered;
import com.cymbalvault.identity.api.QrLabelReleased;
import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.util.UUID;

/**
 * A physical QR label. Its payload is fixed for life, so reprinting a label never changes what it
 * identifies. Labels come and go; the cymbal keeps its own identity throughout.
 */
public final class QrLabel extends AggregateRoot {

  private final UUID id;
  private final QrOrigin origin;
  private final QrPayload payload;
  private final PublicCode publicCode;
  private final Instant registeredAt;
  private final Long version;
  private QrStatus status;
  private UUID cymbalId;

  private QrLabel(
      UUID id,
      QrOrigin origin,
      QrPayload payload,
      PublicCode publicCode,
      Instant registeredAt,
      QrStatus status,
      UUID cymbalId,
      Long version) {
    this.id = id;
    this.origin = origin;
    this.payload = payload;
    this.publicCode = publicCode;
    this.registeredAt = registeredAt;
    this.status = status;
    this.cymbalId = cymbalId;
    this.version = version;
  }

  public static QrLabel generate(VaultAddress vault, Instant now) {
    PublicCode code = PublicCode.random();
    return create(QrOrigin.GENERATED, vault.labelPayload(code), code, now);
  }

  /** Registers a label bought from a third party, identified by exactly what it contains. */
  public static QrLabel preprinted(QrPayload payload, VaultAddress vault, Instant now) {
    if (vault.covers(payload)) {
      throw new RuleViolationException(
          "unknown_vault_label",
          "This code has the address of this vault, but the vault never issued it");
    }
    return create(QrOrigin.PREPRINTED, payload, null, now);
  }

  private static QrLabel create(QrOrigin origin, QrPayload payload, PublicCode code, Instant now) {
    QrLabel label =
        new QrLabel(UUID.randomUUID(), origin, payload, code, now, QrStatus.AVAILABLE, null, null);
    label.raise(new QrLabelRegistered(UUID.randomUUID(), now, label.id, origin.name()));
    return label;
  }

  /** Rebuilds a stored label without raising events. */
  public static QrLabel reconstitute(
      UUID id,
      QrOrigin origin,
      QrPayload payload,
      PublicCode publicCode,
      Instant registeredAt,
      QrStatus status,
      UUID cymbalId,
      long version) {
    return new QrLabel(id, origin, payload, publicCode, registeredAt, status, cymbalId, version);
  }

  /** Assigning a label to the cymbal it already identifies changes nothing. */
  public void assignTo(UUID cymbal, Instant now) {
    if (status == QrStatus.ASSIGNED) {
      if (cymbal.equals(cymbalId)) {
        return;
      }
      throw new ConflictException(
          "label_already_assigned", "This label already identifies another cymbal");
    }
    if (status != QrStatus.AVAILABLE) {
      throw new RuleViolationException(
          "label_not_available",
          status == QrStatus.LOST
              ? "This label is marked as lost. Mark it as found before using it"
              : "This label is retired and cannot be used again");
    }
    status = QrStatus.ASSIGNED;
    cymbalId = cymbal;
    raise(new QrLabelAssigned(UUID.randomUUID(), now, id, cymbal));
  }

  public void unassign(Instant now) {
    if (status != QrStatus.ASSIGNED) {
      throw new RuleViolationException("label_not_assigned", "This label is not assigned");
    }
    leaveFor(QrStatus.AVAILABLE, now);
  }

  public void markLost(Instant now) {
    if (status != QrStatus.AVAILABLE && status != QrStatus.ASSIGNED) {
      throw new RuleViolationException(
          "label_not_in_use", "Only an available or assigned label can be marked as lost");
    }
    leaveFor(QrStatus.LOST, now);
  }

  public void markFound(Instant now) {
    if (status != QrStatus.LOST) {
      throw new RuleViolationException("label_not_lost", "This label is not marked as lost");
    }
    leaveFor(QrStatus.AVAILABLE, now);
  }

  public void retire(Instant now) {
    if (status == QrStatus.RETIRED) {
      throw new RuleViolationException("label_retired", "This label is already retired");
    }
    leaveFor(QrStatus.RETIRED, now);
  }

  private void leaveFor(QrStatus next, Instant now) {
    UUID released = cymbalId;
    status = next;
    cymbalId = null;
    if (released != null) {
      raise(new QrLabelReleased(UUID.randomUUID(), now, id, released, next.name()));
    }
  }

  public UUID id() {
    return id;
  }

  public QrOrigin origin() {
    return origin;
  }

  public QrPayload payload() {
    return payload;
  }

  /** Null for preprinted labels. */
  public PublicCode publicCode() {
    return publicCode;
  }

  public Instant registeredAt() {
    return registeredAt;
  }

  public QrStatus status() {
    return status;
  }

  /** Null unless the label is assigned. */
  public UUID cymbalId() {
    return cymbalId;
  }

  /** Null until the label has been stored once. */
  public Long version() {
    return version;
  }
}
