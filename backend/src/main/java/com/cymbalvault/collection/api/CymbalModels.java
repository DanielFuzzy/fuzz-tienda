package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** What the catalog says about models, for cymbals that are not registered yet. */
public interface CymbalModels {

  record ModelFacts(
      UUID id,
      String displayName,
      String manufacturer,
      String productLine,
      String name,
      String type,
      BigDecimal diameterInches) {}

  /** Unknown ids are absent from the result. */
  Map<UUID, ModelFacts> findAll(Collection<UUID> ids);
}
