package com.cymbalvault.identity.infrastructure;

import com.cymbalvault.identity.domain.QrOrigin;
import com.cymbalvault.identity.domain.QrStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "identity", name = "qr_label")
class QrLabelEntity {

  @Id UUID id;

  @Enumerated(EnumType.STRING)
  QrOrigin origin;

  String payload;
  String lookupKey;
  String publicCode;

  @Enumerated(EnumType.STRING)
  QrStatus status;

  UUID cymbalId;
  Instant registeredAt;
  @Version Long version;
}
