package com.cymbalvault.storage.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One padded compartment, C1 to C8 from left to right as seen from the front. The cymbals stand on
 * their edge and are listed from front to back: the first one can be taken out without moving any
 * other.
 */
public record StorageCompartment(
    UUID id, int number, CompartmentLimits limits, List<UUID> frontToBack) {

  public StorageCompartment {
    if (number < 1 || number > StorageDrawer.COMPARTMENTS) {
      throw new IllegalArgumentException("There is no compartment C" + number);
    }
    frontToBack = List.copyOf(frontToBack);
  }

  /** C1 to C4 are on the left. */
  public boolean isLeft() {
    return number <= StorageDrawer.COMPARTMENTS / 2;
  }

  /** The compartment at the same distance from the other end. */
  public int mirror() {
    return StorageDrawer.COMPARTMENTS + 1 - number;
  }

  /** 0 for C1 and C8, 3 for C4 and C5. */
  public int stepsFromEdge() {
    return Math.min(number, mirror()) - 1;
  }

  StorageCompartment without(UUID cymbalId) {
    return cymbalId != null && frontToBack.contains(cymbalId)
        ? with(frontToBack.stream().filter(id -> !id.equals(cymbalId)).toList())
        : this;
  }

  StorageCompartment with(UUID cymbalId, int index) {
    List<UUID> changed = new ArrayList<>(frontToBack);
    changed.add(index, cymbalId);
    return with(changed);
  }

  StorageCompartment with(CompartmentLimits newLimits) {
    return new StorageCompartment(id, number, newLimits, frontToBack);
  }

  private StorageCompartment with(List<UUID> cymbals) {
    return new StorageCompartment(id, number, limits, cymbals);
  }
}
