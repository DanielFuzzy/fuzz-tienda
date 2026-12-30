package com.cymbalvault.pricing.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * One search of a market for a model.
 *
 * @param cymbalId the cymbal or the draft it was started for
 * @param asked whether the owner asked for it
 * @param finishedAt null while it is going on
 * @param found how many prices it brought
 */
public record MarketSearchRun(
    UUID id,
    UUID cymbalId,
    ModelIdentity model,
    Market market,
    boolean asked,
    Instant requestedAt,
    Instant finishedAt,
    boolean failed,
    int found) {

  /** Searches cost money, and offers don't change every day. */
  private static final Duration GOOD_FOR = Duration.ofDays(30);

  private static final Duration AFTER_FAILURE = Duration.ofDays(1);

  public boolean running() {
    return finishedAt == null;
  }

  /** Whether another one without being asked would be too early. */
  public boolean recent(Instant now) {
    return running() || finishedAt.plus(failed ? AFTER_FAILURE : GOOD_FOR).isAfter(now);
  }
}
