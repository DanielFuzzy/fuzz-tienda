package com.cymbalvault.storage.domain;

import java.util.List;
import java.util.UUID;

/**
 * Where a cymbal should stand. Its position is told by the cymbals in front of it, because an index
 * would change with every cymbal that is put away before it.
 */
public record PlannedPlace(UUID drawerId, int compartment, List<UUID> inFront) {

  public PlannedPlace {
    inFront = List.copyOf(inFront);
  }

  /** Right behind the last of those that belong in front of it, or at the front. */
  int indexIn(StorageCompartment now) {
    int index = 0;
    for (int i = 0; i < now.frontToBack().size(); i++) {
      if (inFront.contains(now.frontToBack().get(i))) {
        index = i + 1;
      }
    }
    return index;
  }

  PlannedPlace renamed(UUID from, UUID to) {
    return new PlannedPlace(
        drawerId, compartment, inFront.stream().map(id -> id.equals(from) ? to : id).toList());
  }

  boolean isSameCompartment(PlannedPlace other) {
    return other != null && drawerId.equals(other.drawerId) && compartment == other.compartment;
  }
}
