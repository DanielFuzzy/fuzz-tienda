package com.cymbalvault.sales.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Sales that were removed are never found. */
public interface SaleRepository {

  void add(Sale sale);

  /** Fails when the sale has changed since it was loaded. */
  void save(Sale sale);

  void remove(Sale sale, Instant now);

  Optional<Sale> findById(UUID id);

  /** The latest first. */
  List<Sale> findAll();
}
