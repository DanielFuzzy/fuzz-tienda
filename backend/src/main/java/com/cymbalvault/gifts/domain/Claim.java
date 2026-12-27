package com.cymbalvault.gifts.domain;

import com.cymbalvault.shared.domain.ConflictException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * One piece for one visitor: held for some time, confirmed when the visitor buys, then delivered.
 *
 * @param code what the visitor tells the owner
 * @param visitor the fingerprint of a random cookie
 */
public record Claim(
    UUID id,
    UUID campaignId,
    String code,
    String visitor,
    State state,
    Instant foundAt,
    Instant heldAt,
    Instant heldUntil,
    Instant changedAt) {

  public enum State {
    HELD,
    CONFIRMED,
    DELIVERED,
    RELEASED
  }

  public static Claim hold(
      UUID campaignId, String code, String visitor, Duration time, Instant now) {
    return new Claim(
        UUID.randomUUID(), campaignId, code, visitor, State.HELD, now, now, now.plus(time), now);
  }

  public boolean expired(Instant now) {
    return state == State.HELD && !now.isBefore(heldUntil);
  }

  /** Whether a piece is waiting for this visitor. */
  public boolean promised(Instant now) {
    return state == State.CONFIRMED || state == State.HELD && !expired(now);
  }

  /** The same visitor has found it again after the time was over. */
  public Claim renew(Duration time, Instant now) {
    return new Claim(id, campaignId, code, visitor, State.HELD, foundAt, now, now.plus(time), now);
  }

  /** Also possible late, as long as a piece is left. */
  public Claim confirm(Stock stock, Instant now) {
    require(State.HELD);
    if (expired(now) && stock.available() == 0) {
      throw new ConflictException("gift_gone", "The time for this gift is over and none is left");
    }
    return in(State.CONFIRMED, now);
  }

  public Claim deliver(Instant now) {
    require(State.CONFIRMED);
    return in(State.DELIVERED, now);
  }

  public Claim release(Instant now) {
    if (state != State.CONFIRMED) {
      require(State.HELD);
    }
    return in(State.RELEASED, now);
  }

  private void require(State needed) {
    if (state != needed) {
      throw new ConflictException(
          "gift_claim_changed", "This is not possible any more. Reload the page");
    }
  }

  private Claim in(State next, Instant now) {
    return new Claim(id, campaignId, code, visitor, next, foundAt, heldAt, heldUntil, now);
  }
}
