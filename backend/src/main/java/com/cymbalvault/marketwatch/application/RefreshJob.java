package com.cymbalvault.marketwatch.application;

import com.cymbalvault.shared.domain.DomainException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Checks a saved offer again in the background, before its content has to be hidden. */
@Component
class RefreshJob implements com.cymbalvault.shared.application.OutboxHandler {

  static final String TOPIC = "marketwatch.refresh";

  private final OfferChecks checks;

  RefreshJob(OfferChecks checks) {
    this.checks = checks;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public Queue queue() {
    return Queue.WAITING;
  }

  @Override
  public void handle(UUID offerId) {
    try {
      checks.check(offerId);
    } catch (DomainException _) {
      // The offer or its provider is gone, or the calls are used up: nothing to try again.
    } catch (ProviderException e) {
      if (e.passes()) {
        throw e;
      }
    }
  }

  @Override
  public void giveUp(UUID offerId) {
    // The content is hidden when it gets too old. The owner can still check it by hand.
  }
}
