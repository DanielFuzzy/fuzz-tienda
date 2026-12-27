package com.cymbalvault.studio.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BackgroundRepository {

  void add(Background background);

  /** Returns false if it does not exist. */
  boolean change(UUID id, Background.Settings settings);

  Optional<Background> find(UUID id);

  /** Oldest first, always in the same order. */
  List<Background> all();
}
