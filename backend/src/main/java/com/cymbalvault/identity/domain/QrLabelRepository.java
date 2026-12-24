package com.cymbalvault.identity.domain;

import java.util.Optional;
import java.util.UUID;

public interface QrLabelRepository {

  Optional<QrLabel> findById(UUID id);

  Optional<QrLabel> findByPayload(QrPayload payload);

  Optional<QrLabel> findByPublicCode(PublicCode code);

  /** The label currently assigned to a cymbal. There is never more than one. */
  Optional<QrLabel> findByCymbal(UUID cymbalId);

  /** Writes at once, so that releasing one label precedes assigning the next. */
  void save(QrLabel label);
}
