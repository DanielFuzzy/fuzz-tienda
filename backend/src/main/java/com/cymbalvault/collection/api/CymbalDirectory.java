package com.cymbalvault.collection.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Lets other modules check and name cymbals without knowing how the collection stores them. */
public interface CymbalDirectory {

  record CymbalReference(UUID id, String displayName, boolean archived) {}

  /** Unknown ids are absent from the result. */
  Map<UUID, CymbalReference> findAll(Collection<UUID> ids);

  default Optional<CymbalReference> find(UUID id) {
    return Optional.ofNullable(findAll(List.of(id)).get(id));
  }
}
