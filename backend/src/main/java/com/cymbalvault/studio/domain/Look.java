package com.cymbalvault.studio.domain;

import java.util.List;
import java.util.Optional;

/** The entries that count at the moment, at most one for each part. */
public record Look(List<LookEntry> entries) {

  public Look {
    entries = List.copyOf(entries);
  }

  public Optional<LookEntry> part(LookPart part) {
    return entries.stream().filter(entry -> entry.part() == part).findFirst();
  }

  /** Close-ups get the straight one, blurred. */
  public Optional<LookEntry> backgroundFor(StudioView view) {
    Optional<LookEntry> straight = part(LookPart.STRAIGHT);
    return view == StudioView.ISOMETRIC ? part(LookPart.ANGLED).or(() -> straight) : straight;
  }
}
