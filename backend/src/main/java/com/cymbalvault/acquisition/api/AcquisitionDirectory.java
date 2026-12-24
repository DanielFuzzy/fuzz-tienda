package com.cymbalvault.acquisition.api;

import java.util.Optional;
import java.util.UUID;

/** Lets other modules attach things to an acquisition. */
public interface AcquisitionDirectory {

  /** The cymbal an acquisition brought in. Empty when there is no such acquisition. */
  Optional<UUID> cymbalOf(UUID acquisitionId);
}
