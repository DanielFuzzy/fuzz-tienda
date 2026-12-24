package com.cymbalvault.collection.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

@Entity
@Table(schema = "collection", name = "manufacturer")
class ManufacturerEntity {

  @Id UUID id;
  String name;
  String country;
  @Version Long version;
}
