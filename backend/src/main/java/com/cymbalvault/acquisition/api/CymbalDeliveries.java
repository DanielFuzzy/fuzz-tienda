package com.cymbalvault.acquisition.api;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Tells other modules which cymbals the owner has bought but does not have yet. */
public interface CymbalDeliveries {

  /** Both days are null when nobody has announced any, the first also for a single day. */
  record Expected(LocalDate from, LocalDate by) {}

  /** What a later message said about a delivery. Null means that it was not mentioned. */
  record News(LocalDate from, LocalDate by, String carrier, String trackingNumber) {}

  /** By cymbal. Whatever is absent is here, or was never followed. */
  Map<UUID, Expected> onTheirWay();

  /** Applies news to the latest purchase of a cymbal, because the owner said that they belong. */
  void update(UUID cymbalId, News news);
}
