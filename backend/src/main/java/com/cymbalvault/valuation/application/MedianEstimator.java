package com.cymbalvault.valuation.application;

import com.cymbalvault.currency.api.ExchangeRates;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.domain.MarketListing;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** The middle price, which one very cheap or very expensive listing can't pull away. */
@Component
class MedianEstimator implements MarketEstimator {

  private static final Logger log = LoggerFactory.getLogger(MedianEstimator.class);

  private final ExchangeRates rates;

  MedianEstimator(ExchangeRates rates) {
    this.rates = rates;
  }

  @Override
  public Optional<Estimate> estimate(String currency, List<MarketListing> listings) {
    List<Money> prices = new ArrayList<>();
    int asked = 0;
    for (MarketListing listing : listings) {
      Optional<Money> price = in(currency, listing);
      if (price.isPresent()) {
        prices.add(price.get());
        asked += listing.kind() == MarketListing.Kind.ASKED ? 1 : 0;
      }
    }
    if (prices.isEmpty()) {
      return Optional.empty();
    }
    prices.sort(Comparator.comparing(Money::amount));
    return Optional.of(
        new Estimate(
            median(prices),
            prices.getFirst(),
            prices.getLast(),
            prices.size(),
            asked,
            listings.size() - prices.size()));
  }

  private Optional<Money> in(String currency, MarketListing listing) {
    Money price = listing.price();
    if (price.currency().equals(currency)) {
      return Optional.of(price);
    }
    try {
      return rates
          .find(price.currency(), currency, listing.seenOn())
          .map(rate -> price.convert(rate.rate(), currency));
    } catch (RuntimeException e) {
      log.warn("No exchange rate for a comparable listing: {}", e.toString());
      return Optional.empty();
    }
  }

  private static Money median(List<Money> sorted) {
    Money upper = sorted.get(sorted.size() / 2);
    BigDecimal lower = sorted.get((sorted.size() - 1) / 2).amount();
    BigDecimal middle =
        lower
            .add(upper.amount())
            .divide(BigDecimal.TWO, upper.amount().scale(), RoundingMode.HALF_UP);
    return new Money(middle, upper.currency());
  }
}
