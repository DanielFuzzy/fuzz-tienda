package com.cymbalvault.aiingestion.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * Suggestions are ready for the owner to review. Nothing has been saved to the collection.
 *
 * @param likely the clearest suggestions of what matters for a price
 */
public record IngestionAnalysisCompleted(
    UUID eventId, Instant occurredAt, UUID sessionId, int proposals, Likely likely)
    implements DomainEvent {

  /**
   * Null is unknown. Every value has the form that a request to the vault would have.
   *
   * @param defects how many kinds of damage are suggested
   */
  public record Likely(
      String manufacturer,
      String productLine,
      String modelName,
      String type,
      String diameterInches,
      String grade,
      int defects,
      String acquiredOn,
      String currency,
      String price,
      String shipping,
      String feesAndTaxes) {}
}
