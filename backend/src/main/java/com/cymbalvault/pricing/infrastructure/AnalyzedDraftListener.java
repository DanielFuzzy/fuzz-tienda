package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.aiingestion.api.IngestionAnalysisCompleted;
import com.cymbalvault.aiingestion.api.IngestionAnalysisCompleted.Likely;
import com.cymbalvault.pricing.application.DraftPriceService;
import com.cymbalvault.pricing.domain.ModelIdentity;
import com.cymbalvault.pricing.domain.PriceDraft;
import com.cymbalvault.pricing.domain.PriceDraft.Paid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Has the price worked out as soon as the photos were read, before the owner looks at them. When
 * the model isn't complete, that happens once the owner has filled in the rest.
 */
@Component
class AnalyzedDraftListener {

  private final DraftPriceService prices;

  AnalyzedDraftListener(DraftPriceService prices) {
    this.prices = prices;
  }

  @EventListener
  void on(IngestionAnalysisCompleted event) {
    Likely likely = event.likely();
    boolean complete =
        Stream.of(
                likely.manufacturer(),
                likely.productLine(),
                likely.modelName(),
                likely.type(),
                likely.diameterInches())
            .allMatch(Objects::nonNull);
    if (complete) {
      prices.prepare(
          new PriceDraft(
              event.sessionId(),
              new ModelIdentity(
                  likely.manufacturer(),
                  likely.productLine(),
                  likely.modelName(),
                  likely.type(),
                  new BigDecimal(likely.diameterInches())),
              likely.grade(),
              likely.defects(),
              paid(likely)));
    }
  }

  private static Paid paid(Likely likely) {
    return likely.price() == null || likely.currency() == null
        ? null
        : new Paid(
            likely.acquiredOn() == null ? null : LocalDate.parse(likely.acquiredOn()),
            likely.currency(),
            amount(likely.price()),
            amount(likely.shipping()),
            amount(likely.feesAndTaxes()));
  }

  private static BigDecimal amount(String value) {
    return value == null ? null : new BigDecimal(value);
  }
}
