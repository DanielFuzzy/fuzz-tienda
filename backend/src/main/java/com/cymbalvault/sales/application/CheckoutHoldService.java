package com.cymbalvault.sales.application;

import com.cymbalvault.sales.api.CheckoutHolds;
import com.cymbalvault.sales.api.SaleOffers;
import com.cymbalvault.sales.api.SaleOffers.State;
import com.cymbalvault.sales.domain.Holds;
import com.cymbalvault.sales.domain.Sale;
import com.cymbalvault.shared.domain.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
class CheckoutHoldService implements CheckoutHolds {

  /** The shop is in Mexico. In the evening it is already tomorrow elsewhere. */
  private static final ZoneId SHOP = ZoneId.of("America/Mexico_City");

  private final Holds holds;
  private final SaleOffers offers;
  private final SaleService sales;
  private final Clock clock;

  CheckoutHoldService(Holds holds, SaleOffers offers, SaleService sales, Clock clock) {
    this.holds = holds;
    this.offers = offers;
    this.sales = sales;
    this.clock = clock;
  }

  @Override
  public Set<UUID> hold(UUID orderId, Collection<UUID> cymbalIds, Instant until) {
    holds.lock(cymbalIds);
    Set<UUID> taken = cymbalIds.stream().filter(this::unavailable).collect(Collectors.toSet());
    if (taken.isEmpty()) {
      Instant now = clock.instant();
      cymbalIds.forEach(each -> holds.add(each, orderId, now, until));
    }
    return taken;
  }

  @Override
  public void release(UUID orderId) {
    holds.removeOf(orderId);
  }

  @Override
  public Set<UUID> sell(UUID orderId, Map<UUID, Money> prices, String note) {
    holds.lock(prices.keySet());
    LocalDate today = LocalDate.ofInstant(clock.instant(), SHOP);
    Set<UUID> impossible = new HashSet<>();
    prices.forEach((cymbal, price) -> {
      boolean held = holds.holderOf(cymbal).filter(orderId::equals).isPresent();
      Sale.Details details = new Sale.Details(today, price, new Sale.Costs(null, null, null), note);
      // Without the hold, it is still theirs if nobody else has it.
      if ((!held && unavailable(cymbal)) || !sales.sellIfFree(cymbal, details)) {
        impossible.add(cymbal);
      }
    });
    holds.removeOf(orderId);
    return impossible;
  }

  /** What is held counts as reserved there. */
  private boolean unavailable(UUID cymbalId) {
    SaleOffers.Offer offer = offers.current().get(cymbalId);
    return offer == null || offer.state() != State.AVAILABLE;
  }
}
