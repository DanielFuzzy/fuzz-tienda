package com.cymbalvault.currency.application;

import com.cymbalvault.currency.api.CurrentRates;
import com.cymbalvault.currency.api.ExchangeRates;
import com.cymbalvault.currency.api.ExchangeRates.Rate;
import com.cymbalvault.shared.domain.Money;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Current rates for prices. Visitors of the shop ask often, so they are kept in memory, and nobody
 * waits long for a service that is slow or down: the price is then only shown as it was set.
 */
@Component
class LatestRates implements CurrentRates {

  private static final Logger LOG = LoggerFactory.getLogger(LatestRates.class);
  private static final Duration FRESH = Duration.ofHours(1);
  private static final Duration RETRY = Duration.ofMinutes(5);
  private static final Duration PATIENCE = Duration.ofSeconds(2);

  /** Banks close for some days, but an older rate says too little about today. */
  private static final int DAYS = 10;

  private record Pair(String from, String to) {}

  private record Known(Optional<Rate> rate, Instant until) {}

  private final ExchangeRates rates;
  private final Clock clock;
  private final Map<Pair, Known> known = new ConcurrentHashMap<>();
  private final Map<Pair, CompletableFuture<Known>> asking = new ConcurrentHashMap<>();

  LatestRates(ExchangeRates rates, Clock clock) {
    this.rates = rates;
    this.clock = clock;
  }

  @Override
  public Optional<Converted> convert(Money amount, String currency) {
    return find(amount.currency(), currency)
        .map(rate -> new Converted(amount.convert(rate.rate(), currency), rate.rateDate()));
  }

  private Optional<Rate> find(String from, String to) {
    Pair pair = new Pair(from, to);
    Known last = known.get(pair);
    if (last == null || !clock.instant().isBefore(last.until())) {
      CompletableFuture<Known> answer = ask(pair);
      if (last == null) {
        last = answer.completeOnTimeout(null, PATIENCE.toMillis(), TimeUnit.MILLISECONDS).join();
      }
    }
    LocalDate oldest = LocalDate.now(clock).minusDays(DAYS);
    return last == null
        ? Optional.empty()
        : last.rate().filter(rate -> !rate.rateDate().isBefore(oldest));
  }

  /** One question at a time for each pair. The answer is kept even if nobody waits for it. */
  private CompletableFuture<Known> ask(Pair pair) {
    CompletableFuture<Known> mine = new CompletableFuture<>();
    CompletableFuture<Known> running = asking.putIfAbsent(pair, mine);
    if (running != null) {
      return running.copy();
    }
    Thread.startVirtualThread(() -> {
      Known answer = fetch(pair);
      known.put(pair, answer);
      asking.remove(pair);
      mine.complete(answer);
    });
    return mine.copy();
  }

  private Known fetch(Pair pair) {
    try {
      return new Known(
          rates.find(pair.from(), pair.to(), LocalDate.now(clock)), clock.instant().plus(FRESH));
    } catch (RuntimeException exception) {
      LOG.warn("No rate from {} to {}", pair.from(), pair.to(), exception);
      Known before = known.get(pair);
      return new Known(
          before == null ? Optional.empty() : before.rate(), clock.instant().plus(RETRY));
    }
  }
}
