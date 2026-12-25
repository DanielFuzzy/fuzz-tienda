package com.cymbalvault.studio.domain;

import java.util.Optional;
import java.util.UUID;

public interface LookRepository {

  void add(LookEntry entry);

  Optional<LookEntry> find(UUID id);

  Look current();
}
