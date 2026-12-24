package com.cymbalvault.collection.domain;

import java.util.Optional;
import java.util.UUID;

public interface CymbalModelRepository {

  Optional<CymbalModel> findById(UUID id);

  /** Finds a model with the same manufacturer, line, name and diameter, ignoring case. */
  Optional<CymbalModel> findEquivalent(CymbalModel model);

  boolean existsByManufacturer(UUID manufacturerId);

  void save(CymbalModel model);

  void delete(UUID id);
}
