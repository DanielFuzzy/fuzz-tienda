package com.cymbalvault.studio.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SceneRepository {

  /** Adding the same one again changes nothing. */
  void add(Scene scene);

  Optional<Scene> find(UUID id);

  /** Those to choose from, the latest first. Retired ones can only be found by their id. */
  List<Scene> all();
}
