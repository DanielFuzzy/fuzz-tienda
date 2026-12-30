package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.api.MarketSearch;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.FoundPrice;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.PriceFindings;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.StatedCondition;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Trusts nothing in the answer that can be checked: the currency, the country and the price. */
@Component
class MexicanMarketSearch implements MarketSearch {

  private static final Logger log = LoggerFactory.getLogger(MexicanMarketSearch.class);

  private static final int LONGEST_TITLE = 300;
  private static final int LONGEST_PLACE = 200;

  /** With fewer, the price of a new one helps. */
  private static final int ENOUGH_USED = 3;

  private static final Duration LONGEST_FIRST = Duration.ofMinutes(7);

  private final CymbalAnalyst analyst;
  private final Clock clock;

  MexicanMarketSearch(CymbalAnalyst analyst, Clock clock) {
    this.analyst = analyst;
    this.clock = clock;
  }

  @Override
  public boolean available() {
    return analyst.available();
  }

  @Override
  public Optional<List<Offer>> inMexico(Model model) {
    String words =
        "%s %s %s, %s inches, %s"
            .formatted(
                model.manufacturer(),
                model.productLine(),
                model.name(),
                model.diameterInches().stripTrailingZeros().toPlainString(),
                model.type().toLowerCase(Locale.ROOT).replace('_', ' '));
    Instant start = clock.instant();
    Optional<List<Offer>> used = search(() -> analyst.searchPrices(words));
    List<Offer> found = new ArrayList<>(used.orElse(List.of()));
    boolean enough = found.stream().filter(Offer::used).count() >= ENOUGH_USED;
    boolean newOne = found.stream().anyMatch(each -> !each.used() && each.sameModel());
    if (enough || newOne) {
      return used;
    }
    // Whoever gave this work would take it for lost and start over.
    if (clock.instant().isAfter(start.plus(LONGEST_FIRST))) {
      return used;
    }
    try {
      Optional<List<Offer>> brandNew = search(() -> analyst.searchNewPrices(words));
      brandNew.ifPresent(found::addAll);
      return used.isEmpty() && brandNew.isEmpty() ? Optional.empty() : Optional.of(found);
    } catch (RuntimeException exception) {
      if (found.isEmpty()) {
        throw exception;
      }
      log.warn("New prices could not be searched for: {}", exception.getMessage());
      return used;
    }
  }

  private static Optional<List<Offer>> search(Supplier<PriceFindings> question) {
    try {
      List<FoundPrice> prices = question.get().prices();
      List<Offer> offers =
          prices.stream()
              .filter(MexicanMarketSearch::believable)
              .map(MexicanMarketSearch::offer)
              .toList();
      log.info("Prices found on the web: {}, of which usable: {}", prices.size(), offers.size());
      return Optional.of(offers);
    } catch (AnalysisImpossibleException exception) {
      log.warn("The market could not be searched: {}", exception.getMessage());
      return Optional.empty();
    }
  }

  private static boolean believable(FoundPrice each) {
    return each.price() > 0
        && "MXN".equalsIgnoreCase(each.currency())
        && each.title() != null
        && !each.title().isBlank()
        && !foreign(each.url());
  }

  /** Other countries write their prices with the same sign as Mexico. */
  static boolean foreign(String url) {
    try {
      String host = URI.create(url).getHost();
      String country = host.substring(host.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
      return country.length() == 2 && !country.equals("mx");
    } catch (IllegalArgumentException | NullPointerException _) {
      return true;
    }
  }

  private static Offer offer(FoundPrice each) {
    return new Offer(
        Text.shortened(each.title(), LONGEST_TITLE),
        each.url().strip(),
        BigDecimal.valueOf(each.price()),
        each.used(),
        each.condition() == null || each.condition() == StatedCondition.UNKNOWN
            ? null
            : each.condition().name(),
        each.sameModel(),
        Text.shortened(each.offered(), LONGEST_TITLE),
        Text.shortened(each.place(), LONGEST_PLACE));
  }
}
