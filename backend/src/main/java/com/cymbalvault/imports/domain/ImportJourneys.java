package com.cymbalvault.imports.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ImportJourneys {

  /** Fails with a conflict when the find is followed already. */
  void add(ImportJourney journey);

  /** Fails with a conflict when it was changed since it was read. */
  void save(ImportJourney journey);

  Optional<ImportJourney> find(UUID id);

  /** The one that was bought last comes first. */
  List<ImportJourney> findAll();
}
