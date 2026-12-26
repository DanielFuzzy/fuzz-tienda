package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.storage.domain.CymbalFacts;
import com.cymbalvault.storage.domain.StorageUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Translates what the collection knows about cymbals into the terms of storage. */
final class CymbalMeasurements {

  private CymbalMeasurements() {}

  static Map<UUID, CymbalFacts> of(CymbalDirectory directory, List<StorageUnit> units) {
    return ofIds(directory, contents(units));
  }

  static Map<UUID, CymbalFacts> ofIds(CymbalDirectory directory, List<UUID> ids) {
    return translate(directory.physicalFacts(ids));
  }

  static Map<UUID, CymbalFacts> translate(Map<UUID, PhysicalFacts> cymbals) {
    return cymbals.values().stream()
        .map(CymbalMeasurements::translate)
        .collect(Collectors.toMap(CymbalFacts::id, facts -> facts));
  }

  static List<UUID> contents(List<StorageUnit> units) {
    return units.stream()
        .flatMap(unit -> unit.stacks().stream())
        .flatMap(stack -> stack.cymbals().stream())
        .toList();
  }

  static CymbalFacts translate(PhysicalFacts facts) {
    return new CymbalFacts(
        facts.cymbal().id(),
        facts.type(),
        facts.diameterInches(),
        facts.weightGrams(),
        facts.weightMeasured());
  }
}
