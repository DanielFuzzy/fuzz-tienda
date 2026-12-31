package com.cymbalvault.bargaining.infrastructure;

import com.cymbalvault.access.api.AccountDeleted;
import com.cymbalvault.bargaining.application.OfferService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** A deleted account leaves no offers behind. Runs in the transaction that deletes it. */
@Component
class DeletedAccountListener {

  private final OfferService offers;

  DeletedAccountListener(OfferService offers) {
    this.offers = offers;
  }

  @EventListener
  void on(AccountDeleted event) {
    offers.forget(event.accountId());
  }
}
