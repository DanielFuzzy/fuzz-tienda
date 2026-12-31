package com.cymbalvault.bargaining.presentation;

import com.cymbalvault.access.api.SignedInAccounts;
import com.cymbalvault.bargaining.application.OfferViews.ClientOffer;
import com.cymbalvault.bargaining.application.OfferViews.Openness;
import com.cymbalvault.bargaining.application.PriceOfferService;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Offers seen from the shop: whether a cymbal takes them, for everybody, and a person's own offers
 * below /api/me, so that nobody sees anybody else's.
 */
@RestController
class OfferController {

  /**
   * @param amount in the currency of the cymbal's price, in whole units
   * @param message optional, up to 500 characters
   */
  record NewOffer(UUID cymbalId, BigDecimal amount, String message) {}

  private final PriceOfferService offers;
  private final SignedInAccounts accounts;

  OfferController(PriceOfferService offers, SignedInAccounts accounts) {
    this.offers = offers;
    this.accounts = accounts;
  }

  /** Below the showroom, so that visitors see the button too and sign in once they tap it. */
  @GetMapping("/api/showroom/cymbals/{cymbalId}/offers")
  Openness openness(@PathVariable UUID cymbalId) {
    return offers.openness(cymbalId);
  }

  @GetMapping("/api/me/offers")
  List<ClientOffer> mine(Principal me) {
    return offers.mine(account(me));
  }

  @PostMapping("/api/me/offers")
  @ResponseStatus(HttpStatus.CREATED)
  ClientOffer make(@RequestBody NewOffer offer, Principal me) {
    if (offer.cymbalId() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Which cymbal?");
    }
    return offers.make(account(me), offer.cymbalId(), offer.amount(), offer.message());
  }

  /** Takes the price that the shop proposed. */
  @PostMapping("/api/me/offers/{offerId}/accept")
  ClientOffer takeCounter(@PathVariable UUID offerId, Principal me) {
    return offers.takeCounter(account(me), offerId);
  }

  /** Takes the offer back, or turns down the shop's price. */
  @PostMapping("/api/me/offers/{offerId}/withdraw")
  ClientOffer withdraw(@PathVariable UUID offerId, Principal me) {
    return offers.withdraw(account(me), offerId);
  }

  private UUID account(Principal me) {
    return accounts
        .idOf(me)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
  }
}
