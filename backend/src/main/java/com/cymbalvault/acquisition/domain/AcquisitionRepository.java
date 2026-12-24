package com.cymbalvault.acquisition.domain;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Removed acquisitions are never returned. */
public interface AcquisitionRepository {

  void add(Acquisition acquisition);

  /** Fails when the acquisition has changed since it was loaded. */
  void save(Acquisition acquisition);

  Optional<Acquisition> findById(UUID id);

  /** Most recently acquired first, unknown dates last. */
  List<Acquisition> findAll();

  /** Replaces an earlier conversion into the same currency. Those into others stay. */
  void saveConversion(UUID acquisitionId, Conversion conversion);

  /** The stored conversions into one currency, by acquisition. They may be outdated. */
  Map<UUID, Conversion> conversionsInto(String currency);
}
