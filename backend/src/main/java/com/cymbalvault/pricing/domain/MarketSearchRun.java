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
 * @param newOnesToo false for one from before new cymbals were looked for as well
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
    int found,
    boolean newOnesToo) {

  /** Searches cost money, and offers don't change every day. */
  private static final Duration GOOD_FOR = Duration.ofDays(30);

  /** Also after finding nothing, because every cymbal needs a price. */
  private static final Duration AFTER_FAILURE = Duration.ofDays(1);

  public boolean running() {
    return finishedAt == null;
  }

  /** Whether another one without being asked would be too early. */
  public boolean recent(Instant now) {
    return running()
        || newOnesToo
            && finishedAt.plus(failed || found == 0 ? AFTER_FAILURE : GOOD_FOR).isAfter(now);
  }
}
