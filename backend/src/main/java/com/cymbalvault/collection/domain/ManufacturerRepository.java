package com.cymbalvault.collection.domain;

import java.util.Optional;
import java.util.UUID;

public interface ManufacturerRepository {

  Optional<Manufacturer> findById(UUID id);

  /** Compares names ignoring case. */
  Optional<Manufacturer> findByName(String name);

  void save(Manufacturer manufacturer);

  void delete(UUID id);
}
