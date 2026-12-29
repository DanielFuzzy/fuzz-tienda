package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Lets other modules check, name and measure cymbals without knowing how they are stored. */
public interface CymbalDirectory {

  record CymbalReference(UUID id, String displayName, boolean archived) {}

  /**
   * What matters for handling the object. The weight is null when it is unknown, and measured only
   * when the owner said so.
   */
  record PhysicalFacts(
      CymbalReference cymbal,
      String type,
      BigDecimal diameterInches,
      Integer weightGrams,
      boolean weightMeasured) {}

  /** Unknown ids are absent from the result. */
  Map<UUID, CymbalReference> findAll(Collection<UUID> ids);

  default Optional<CymbalReference> find(UUID id) {
    return Optional.ofNullable(findAll(List.of(id)).get(id));
  }

  /** Unknown ids are absent from the result. */
  Map<UUID, PhysicalFacts> physicalFacts(Collection<UUID> ids);

  /** Every cymbal that is not archived, by name. */
  List<CymbalReference> inCollection();

  Optional<UUID> modelOf(UUID id);

  /** With archived ones. */
  List<CymbalReference> ofModel(UUID modelId);

  /** All cymbals of the model of this one, with itself and with archived ones. */
  default List<CymbalReference> sameModel(UUID id) {
    return modelOf(id).map(this::ofModel).orElse(List.of());
  }

  /** The type names that {@link PhysicalFacts} can contain. */
  Set<String> types();
}
