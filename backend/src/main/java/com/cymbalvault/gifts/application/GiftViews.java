package com.cymbalvault.gifts.application;

import com.cymbalvault.gifts.domain.Figure;
import com.cymbalvault.gifts.domain.GiftDetails;
import com.cymbalvault.gifts.domain.Placement;
import com.cymbalvault.gifts.domain.Stage;
import java.time.Instant;
import java.util.UUID;

/**
 * What the owner sees, and what visitors see. They share no record, so that nothing slips through.
 */
public final class GiftViews {

  private GiftViews() {}

  public record GiftView(
      UUID id,
      GiftDetails details,
      boolean hasPicture,
      Stage stage,
      int available,
      int reserved,
      int delivered,
      Instant createdAt,
      Instant updatedAt,
      long version) {}

  public enum ClaimStage {
    HELD,
    /** Held too long. The piece is back in stock. */
    EXPIRED,
    CONFIRMED,
    DELIVERED,
    RELEASED
  }

  public record ClaimView(
      UUID id,
      UUID giftId,
      String giftName,
      String code,
      ClaimStage stage,
      Instant foundAt,
      Instant heldUntil) {}

  /** A gift that a visitor can see now. How many there are is not public. */
  public record FoundableGift(
      UUID id,
      String name,
      String description,
      Figure figure,
      Placement placement,
      OwnClaim claim) {}

  /**
   * What the visitor has found.
   *
   * @param heldUntil null once the owner has confirmed it, because it then no longer ends
   */
  public record OwnClaim(String code, Instant heldUntil) {}
}
