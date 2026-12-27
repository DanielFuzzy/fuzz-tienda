package com.cymbalvault.studio.domain;

import java.util.Optional;
import java.util.UUID;

public interface LogoRepository {

  void add(Logo logo);

  Optional<Logo> find(UUID id);

  Optional<Logo> current();
}
