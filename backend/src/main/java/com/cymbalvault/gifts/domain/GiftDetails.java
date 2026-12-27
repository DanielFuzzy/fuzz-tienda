package com.cymbalvault.gifts.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;

/**
 * What the owner writes down about a gift.
 *
 * @param description visitors read it
 * @param note only for the owner
 * @param holdHours how long a found piece waits for a purchase
 */
public record GiftDetails(
    String name,
    String description,
    String note,
    Figure figure,
    int totalQuantity,
    Instant startsAt,
    Instant endsAt,
    int holdHours,
    Placement placement) {

  public GiftDetails {
    name = Text.required(name, "Name", 80);
    description = Text.optional(description, "Description", 500);
    note = Text.optional(note, "Note", 1000);
    if (totalQuantity < 1 || totalQuantity > 100_000) {
      throw new RuleViolationException(
          "gift_quantity_invalid", "The quantity goes from 1 to 100,000");
    }
    if (!endsAt.isAfter(startsAt)) {
      throw new RuleViolationException("gift_period_invalid", "The end must be after the start");
    }
    if (holdHours < 1 || holdHours > 720) {
      throw new RuleViolationException(
          "gift_hold_invalid", "A gift can be kept for 1 to 720 hours");
    }
  }
}
