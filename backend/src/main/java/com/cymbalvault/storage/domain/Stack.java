package com.cymbalvault.storage.domain;

import java.util.List;
import java.util.UUID;

/** Cymbals lying on each other, listed from bottom to top. Changed only through its unit. */
public record Stack(UUID id, StackSettings settings, List<UUID> cymbals) {

  public Stack {
    cymbals = List.copyOf(cymbals);
  }

  public boolean isFull() {
    return cymbals.size() >= settings.maxCymbals();
  }

  Stack with(StackSettings changed) {
    return new Stack(id, changed, cymbals);
  }

  Stack with(List<UUID> changed) {
    return new Stack(id, settings, changed);
  }
}
