package com.cymbalvault.storage.application;

import com.cymbalvault.storage.domain.StorageMovement;
import com.cymbalvault.storage.domain.StorageMovement.Kind;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port for what happened in the drawers. Entries are only ever added. */
public interface MovementLog {

  /** A place by the names it has for the owner: "Drawer 1", "C3", or a unit and its stack. */
  record NamedPlace(String unitName, String placeName, Integer frontToBack) {}

  /** A missing origin or destination is null. */
  record Entry(
      UUID cymbalId,
      Kind kind,
      NamedPlace from,
      NamedPlace to,
      String reason,
      Instant occurredAt) {}

  /** The place of a cymbal that is out for now. */
  record TakenOut(
      UUID cymbalId, UUID compartmentId, int frontToBack, String reason, Instant takenOutAt) {}

  void add(StorageMovement movement);

  /** Newest first. */
  List<Entry> of(UUID cymbalId);

  /** Newest first. */
  List<Entry> latest(int count);

  /** Cymbals that were taken out of a drawer and have not been stored anywhere since. */
  List<TakenOut> takenOut();

  default Optional<TakenOut> takenOut(UUID cymbalId) {
    return takenOut().stream().filter(each -> each.cymbalId().equals(cymbalId)).findFirst();
  }
}
