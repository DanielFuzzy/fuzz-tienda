package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lets another module name a model that the owner has confirmed. */
public interface CatalogEntries {

  record ModelDescription(
      String manufacturer,
      String productLine,
      String name,
      String type,
      BigDecimal diameterInches,
      String alloy) {}

  /**
   * The entry of the catalog with this name and size, or a new one. Joins the caller's transaction.
   */
  UUID findOrCreate(ModelDescription model);

  /** Changes nothing. */
  Optional<UUID> find(ModelDescription model);

  record RelatedModel(UUID id, boolean sameMaker) {}

  /** Other models of the same type whose size differs by an inch at most. */
  List<RelatedModel> related(ModelDescription model);
}
