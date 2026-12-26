package com.cymbalvault.storage.domain;

import com.cymbalvault.storage.domain.StorageDrawer.Origin;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

/** Two empty drawers, and cymbals to fill them. */
final class DrawerFixture {

  final Map<UUID, CymbalFacts> facts = new HashMap<>();
  final StorageDrawer first = drawer(1);
  final StorageDrawer second = drawer(2);
  final List<StorageDrawer> both = List.of(first, second);

  static StorageDrawer drawer(int number) {
    return new StorageDrawer(
        UUID.randomUUID(),
        number,
        new DrawerSettings(300_000, false, null),
        IntStream.rangeClosed(1, 8)
            .mapToObj(n ->
                new StorageCompartment(UUID.randomUUID(), n, CompartmentLimits.UNKNOWN, List.of()))
            .toList(),
        0);
  }

  CymbalFacts measured(String inches, int grams) {
    return known(new CymbalFacts(UUID.randomUUID(), "CRASH", new BigDecimal(inches), grams, true));
  }

  CymbalFacts estimated(String inches, int grams) {
    return known(new CymbalFacts(UUID.randomUUID(), "CRASH", new BigDecimal(inches), grams, false));
  }

  CymbalFacts unweighed(String inches) {
    return known(new CymbalFacts(UUID.randomUUID(), "CRASH", new BigDecimal(inches), null, false));
  }

  private CymbalFacts known(CymbalFacts cymbal) {
    facts.put(cymbal.id(), cymbal);
    return cymbal;
  }

  /** Behind whatever is there already. */
  CymbalFacts put(CymbalFacts cymbal, StorageDrawer drawer, int compartment) {
    return put(cymbal, drawer, compartment, drawer.compartment(compartment).frontToBack().size());
  }

  CymbalFacts put(CymbalFacts cymbal, StorageDrawer drawer, int compartment, int index) {
    drawer.put(cymbal, compartment, index, Origin.NOT_STORED, null, facts, Instant.EPOCH);
    return cymbal;
  }
}
