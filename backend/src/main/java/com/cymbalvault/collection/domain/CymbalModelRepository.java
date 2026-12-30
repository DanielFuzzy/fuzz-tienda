package com.cymbalvault.collection.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CymbalModelRepository {

  Optional<CymbalModel> findById(UUID id);

  /** Finds a model with the same manufacturer, line, name and diameter, ignoring case. */
  Optional<CymbalModel> findEquivalent(CymbalModel model);

  /** Of this type, and with both sizes included. */
  List<CymbalModel> findByType(CymbalType type, BigDecimal smallest, BigDecimal largest);

  boolean existsByManufacturer(UUID manufacturerId);

  void save(CymbalModel model);

  void delete(UUID id);
}
