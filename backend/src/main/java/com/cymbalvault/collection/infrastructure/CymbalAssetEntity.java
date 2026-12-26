package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.domain.ArchiveReason;
import com.cymbalvault.collection.domain.WeightSource;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "collection", name = "cymbal_asset")
class CymbalAssetEntity {

  @Id UUID id;
  UUID modelId;
  String nickname;
  String serialNumber;
  Integer weightGrams;

  @Enumerated(EnumType.STRING)
  WeightSource weightSource;

  Integer productionYear;
  String finish;
  String markings;
  String notes;
  Instant registeredAt;

  @Enumerated(EnumType.STRING)
  ArchiveReason archiveReason;

  Instant archivedAt;
  @Version Long version;
}
