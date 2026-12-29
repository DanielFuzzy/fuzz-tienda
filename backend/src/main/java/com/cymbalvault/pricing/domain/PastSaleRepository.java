package com.cymbalvault.pricing.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface PastSaleRepository {

  /** Returns false when this row of the list was saved before. */
  boolean add(PastSale sale);

  /** Returns false when there is no such sale. */
  boolean remove(UUID id, Instant now);

  /** The latest first. */
  List<PastSale> all();

  /** The latest first. */
  List<PastSale> ofModel(UUID modelId);
}
