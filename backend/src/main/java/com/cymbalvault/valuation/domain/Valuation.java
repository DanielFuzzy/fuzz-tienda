package com.cymbalvault.valuation.domain;

import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import com.cymbalvault.valuation.api.ValuationRecorded;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * An estimate of what one cymbal was worth on a day. It is not a price anybody has offered. A new
 * opinion is a new valuation, so the history shows what was thought when.
 */
public final class Valuation extends AggregateRoot {

  public static final int MAX_LISTINGS = 20;

  /** Everything the owner says about an estimate. */
  public record Details(
      Money amount,
      LocalDate valuedOn,
      ValuationMethod method,
      Confidence confidence,
      List<MarketListing> listings,
      String notes) {

    public Details {
      Objects.requireNonNull(amount);
      Objects.requireNonNull(valuedOn);
      Objects.requireNonNull(method);
      Objects.requireNonNull(confidence);
      listings = List.copyOf(listings);
      notes = Text.optional(notes, "Notes", 2000);
      if (method == ValuationMethod.COMPARABLE_LISTINGS && listings.isEmpty()) {
        throw new RuleViolationException(
            "listings_required", "Add at least one listing that the estimate is based on");
      }
      if (listings.size() > MAX_LISTINGS) {
        throw new RuleViolationException(
            "too_many_listings", "A valuation has at most " + MAX_LISTINGS + " listings");
      }
    }
  }

  private final UUID id;
  private final UUID cymbalId;
  private final Details details;
  private final Instant recordedAt;

  /** For the repository. New ones come from {@link #record}. */
  public Valuation(UUID id, UUID cymbalId, Details details, Instant recordedAt) {
    this.id = id;
    this.cymbalId = cymbalId;
    this.details = details;
    this.recordedAt = recordedAt;
  }

  public static Valuation record(UUID cymbalId, Details details, Instant now) {
    Valuation valuation = new Valuation(UUID.randomUUID(), cymbalId, details, now);
    valuation.raise(new ValuationRecorded(UUID.randomUUID(), now, valuation.id, cymbalId));
    return valuation;
  }

  public UUID id() {
    return id;
  }

  public UUID cymbalId() {
    return cymbalId;
  }

  public Details details() {
    return details;
  }

  public Instant recordedAt() {
    return recordedAt;
  }
}
