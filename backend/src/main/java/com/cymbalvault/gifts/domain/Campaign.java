package com.cymbalvault.gifts.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.util.UUID;

/**
 * A gift that visitors can find for some time. It is paused, never deleted.
 *
 * @param pictureId the owner's own picture, or null
 */
public record Campaign(
    UUID id,
    GiftDetails details,
    UUID pictureId,
    State state,
    Instant createdAt,
    Instant updatedAt,
    long version) {

  /** Only what the owner decided. */
  public enum State {
    DRAFT,
    ACTIVE,
    PAUSED
  }

  public static Campaign draft(GiftDetails details, Instant now) {
    return new Campaign(UUID.randomUUID(), details, null, State.DRAFT, now, now, 0);
  }

  public Stage stage(Instant now, Stock stock) {
    if (state == State.DRAFT) {
      return Stage.DRAFT;
    }
    if (!now.isBefore(details.endsAt())) {
      return Stage.EXPIRED;
    }
    if (state == State.PAUSED) {
      return Stage.PAUSED;
    }
    if (now.isBefore(details.startsAt())) {
      return Stage.SCHEDULED;
    }
    return stock.available() > 0 ? Stage.ACTIVE : Stage.EXHAUSTED;
  }

  /** Never below what is promised or given away already. */
  public Campaign edit(GiftDetails changed, Stock stock, Instant now) {
    if (changed.totalQuantity() < stock.reserved() + stock.delivered()) {
      throw new ConflictException(
          "gift_quantity_taken",
          "%d pieces are already reserved or delivered"
              .formatted(stock.reserved() + stock.delivered()));
    }
    return with(changed, pictureId, state, now);
  }

  public Campaign show(UUID picture, Instant now) {
    return with(details, picture, state, now);
  }

  public Campaign resume(Instant now) {
    return with(details, pictureId, State.ACTIVE, now);
  }

  public Campaign pause(Instant now) {
    if (state != State.ACTIVE) {
      throw new ConflictException("gift_not_active", "Only an active gift can be paused");
    }
    return with(details, pictureId, State.PAUSED, now);
  }

  private Campaign with(GiftDetails changed, UUID picture, State next, Instant now) {
    if (next != State.DRAFT && changed.figure() == Figure.OWN && picture == null) {
      throw new RuleViolationException(
          "gift_picture_missing", "Upload a picture of the gift first");
    }
    return new Campaign(id, changed, picture, next, createdAt, now, version);
  }
}
