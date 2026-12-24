package com.cymbalvault.valuation.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Removed valuations are never returned. */
public interface ValuationRepository {

  void add(Valuation valuation);

  /** For records made by mistake. The row stays in the database. */
  void remove(UUID id, Instant now);

  Optional<Valuation> findById(UUID id);

  /** Latest estimate first. */
  List<Valuation> findAll();

  /** Replaces an earlier conversion into the same currency. Those into others stay. */
  void saveConversion(UUID valuationId, Conversion conversion);

  /** The stored conversions into one currency, by valuation. */
  Map<UUID, Conversion> conversionsInto(String currency);
}
