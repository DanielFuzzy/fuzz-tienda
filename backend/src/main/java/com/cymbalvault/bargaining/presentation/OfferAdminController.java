package com.cymbalvault.bargaining.presentation;

import com.cymbalvault.bargaining.application.OfferViews.Rules;
import com.cymbalvault.bargaining.application.OfferViews.ShopOffer;
import com.cymbalvault.bargaining.application.PriceOfferService;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For admins: the offers of every client, the answers to them and the rules about them. */
@RestController
@RequestMapping("/api/offers")
class OfferAdminController {

  /**
   * @param version the one the offer had when it was read
   * @param note optional, for the client
   * @param price only for a price of the shop's own
   */
  record Answer(int version, String note, BigDecimal price) {}

  record RulesChange(boolean enabled, int minimumPercent) {}

  record FixedPrice(boolean fixedPrice) {}

  private final PriceOfferService offers;

  OfferAdminController(PriceOfferService offers) {
    this.offers = offers;
  }

  /** At most the latest 500. */
  @GetMapping
  List<ShopOffer> all(@RequestParam(defaultValue = "true") boolean open) {
    return offers.all(open);
  }

  @PostMapping("/{offerId}/accept")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void accept(@PathVariable UUID offerId, @RequestBody Answer answer, Principal me) {
    offers.accept(offerId, answer.version(), answer.note(), me.getName());
  }

  @PostMapping("/{offerId}/decline")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void decline(@PathVariable UUID offerId, @RequestBody Answer answer, Principal me) {
    offers.decline(offerId, answer.version(), answer.note(), me.getName());
  }

  @PostMapping("/{offerId}/counter")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void counter(@PathVariable UUID offerId, @RequestBody Answer answer, Principal me) {
    offers.counter(offerId, answer.version(), answer.price(), answer.note(), me.getName());
  }

  @GetMapping("/rules")
  Rules rules() {
    return offers.rules();
  }

  @PutMapping("/rules")
  Rules changeRules(@RequestBody RulesChange change, Principal me) {
    return offers.changeRules(change.enabled(), change.minimumPercent(), me.getName());
  }

  @GetMapping("/cymbals/{cymbalId}")
  FixedPrice fixedPrice(@PathVariable UUID cymbalId) {
    return new FixedPrice(offers.fixedPrice(cymbalId));
  }

  @PutMapping("/cymbals/{cymbalId}")
  FixedPrice fixPrice(@PathVariable UUID cymbalId, @RequestBody FixedPrice change, Principal me) {
    offers.fixPrice(cymbalId, change.fixedPrice(), me.getName());
    return change;
  }
}
