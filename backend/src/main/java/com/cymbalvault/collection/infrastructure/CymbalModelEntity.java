package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.domain.CymbalType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(schema = "collection", name = "cymbal_model")
class CymbalModelEntity {

  @Id UUID id;
  UUID manufacturerId;
  String productLine;
  String name;

  @Enumerated(EnumType.STRING)
  CymbalType type;

  BigDecimal diameterInches;
  String alloy;
  @Version Long version;
}
