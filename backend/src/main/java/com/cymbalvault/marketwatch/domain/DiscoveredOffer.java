package com.cymbalvault.marketwatch.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * An offer of an outside provider, kept apart from the vault's own cymbals. The provider and its id
 * identify it, so two providers never share an offer, however alike their titles are.
 *
 * @param listing what the provider said the last time, or null once it may no longer be kept
 * @param lastCheckedAt when the provider last confirmed what is shown
 * @param firstExecutionId the run that found it first
 */
public record DiscoveredOffer(
    UUID id,
    String provider,
    String marketplace,
    String externalId,
    EquipmentCategory category,
    Listing listing,
    Availability availability,
    Instant firstSeenAt,
    Instant lastSeenAt,
    Instant lastCheckedAt,
    UUID firstExecutionId,
    Instant contentRemovedAt) {

  public static DiscoveredOffer found(
      String provider,
      String marketplace,
      EquipmentCategory category,
      Listing listing,
      UUID executionId,
      Instant now) {
    return new DiscoveredOffer(
        UUID.randomUUID(),
        provider,
        marketplace,
        listing.externalId(),
        category,
        listing,
        listing.availability(),
        now,
        now,
        now,
        executionId,
        null);
  }

  /** Seen again in a search: what the provider says now replaces what it said before. */
  public DiscoveredOffer seenAgain(Listing latest, Instant now) {
    return new DiscoveredOffer(
        id,
        provider,
        marketplace,
        externalId,
        category,
        latest,
        latest.availability(),
        firstSeenAt,
        now,
        now,
        firstExecutionId,
        null);
  }

  /** The provider was asked about this offer alone. */
  public DiscoveredOffer checked(Listing latest, Instant now) {
    return new DiscoveredOffer(
        id,
        provider,
        marketplace,
        externalId,
        category,
        latest,
        latest.availability(),
        firstSeenAt,
        lastSeenAt,
        now,
        firstExecutionId,
        null);
  }

  /** The provider says it is gone. What it said before stays until it may no longer be kept. */
  public DiscoveredOffer gone(Instant now) {
    return new DiscoveredOffer(
        id,
        provider,
        marketplace,
        externalId,
        category,
        listing,
        Availability.ENDED,
        firstSeenAt,
        lastSeenAt,
        now,
        firstExecutionId,
        contentRemovedAt);
  }

  /** Whether price, shipping or availability differ from before. */
  public boolean differsFrom(Listing latest) {
    return listing == null
        || availability != latest.availability()
        || !same(listing.price(), latest.price())
        || !Objects.equals(listing.currency(), latest.currency())
        || !same(listing.shippingCost(), latest.shippingCost());
  }

  private static boolean same(java.math.BigDecimal a, java.math.BigDecimal b) {
    return a == null ? b == null : b != null && a.compareTo(b) == 0;
  }
}
