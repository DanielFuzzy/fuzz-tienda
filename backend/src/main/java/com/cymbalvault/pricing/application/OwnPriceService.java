package com.cymbalvault.pricing.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalModels;
import com.cymbalvault.collection.api.CymbalModels.ModelFacts;
import com.cymbalvault.pricing.domain.Likeness;
import com.cymbalvault.pricing.domain.Likeness.Known;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.OwnPrice;
import com.cymbalvault.pricing.domain.OwnPriceRepository;
import com.cymbalvault.pricing.domain.PastSaleRepository;
import com.cymbalvault.sales.api.SalePrices;
import com.cymbalvault.sales.api.SalePrices.SoldCymbal;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Selling prices that the owner sets by hand for finds, and what the owner sold or priced before
 * that is like a find. Nothing here asks an AI or searches the web.
 */
@Service
@Transactional
public class OwnPriceService {

  /** The owner sells here, like the estimates of finds. */
  private static final Market MARKET = MarketResearch.MARKET;

  private static final int MOST = 6;

  /**
   * @param sold false when it is only a price that the owner set for another find
   */
  public record Similar(
      String title,
      BigDecimal price,
      String currency,
      LocalDate day,
      String grade,
      Likeness likeness,
      boolean sold) {}

  private final OwnPriceRepository prices;
  private final PastSaleRepository pastSales;
  private final SalePrices sales;
  private final CymbalDirectory cymbals;
  private final CymbalModels models;
  private final Clock clock;

  OwnPriceService(
      OwnPriceRepository prices,
      PastSaleRepository pastSales,
      SalePrices sales,
      CymbalDirectory cymbals,
      CymbalModels models,
      Clock clock) {
    this.prices = prices;
    this.pastSales = pastSales;
    this.sales = sales;
    this.cymbals = cymbals;
    this.models = models;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<OwnPrice> all() {
    return prices.all();
  }

  public OwnPrice set(UUID id, BigDecimal price, Known cymbal) {
    if (cymbal.type() != null && !cymbals.types().contains(cymbal.type())) {
      throw new RuleViolationException("type_unknown", "This type of cymbal does not exist");
    }
    OwnPrice own = new OwnPrice(id, MARKET, price, cymbal, clock.instant());
    prices.save(own);
    return own;
  }

  public void remove(UUID id) {
    prices.remove(id);
  }

  /** The closest first, and of those the latest. Only prices of the same market. */
  @Transactional(readOnly = true)
  public List<Similar> similar(UUID id, Known cymbal) {
    List<Similar> found = new ArrayList<>();
    String currency = MARKET.currency();

    var before = pastSales.all().stream().filter(each -> each.market() == MARKET).toList();
    List<SoldCymbal> recorded =
        sales.allSold().stream()
            .filter(each -> each.sold().price().currency().equals(currency))
            .toList();
    Map<UUID, UUID> modelOf = new HashMap<>();
    for (SoldCymbal each : recorded) {
      cymbals.modelOf(each.cymbalId()).ifPresent(model -> modelOf.put(each.cymbalId(), model));
    }
    Set<UUID> ids = new HashSet<>(modelOf.values());
    before.forEach(each -> ids.add(each.modelId()));
    Map<UUID, ModelFacts> facts = models.findAll(ids);

    for (var each : before) {
      add(
          found,
          cymbal,
          facts.get(each.modelId()),
          each.title(),
          each.price(),
          each.soldOn(),
          each.grade());
    }
    for (SoldCymbal each : recorded) {
      ModelFacts model = facts.get(modelOf.get(each.cymbalId()));
      add(
          found,
          cymbal,
          model,
          model == null ? null : model.displayName(),
          each.sold().price().amount(),
          each.sold().soldOn(),
          null);
    }
    for (OwnPrice each : prices.all()) {
      String title = each.cymbal().displayName();
      if (!each.id().equals(id) && each.market() == MARKET && title != null) {
        Likeness.between(cymbal, each.cymbal())
            .ifPresent(likeness ->
                found.add(
                    new Similar(
                        title,
                        each.price(),
                        currency,
                        each.setAt().atZone(ZoneOffset.UTC).toLocalDate(),
                        null,
                        likeness,
                        false)));
      }
    }
    return found.stream()
        .sorted(
            Comparator.comparing(Similar::likeness)
                .thenComparing(Similar::sold, Comparator.reverseOrder())
                .thenComparing(Similar::day, Comparator.reverseOrder()))
        .limit(MOST)
        .toList();
  }

  private static void add(
      List<Similar> found,
      Known cymbal,
      ModelFacts model,
      String title,
      BigDecimal price,
      LocalDate day,
      String grade) {
    if (model == null) {
      return;
    }
    Known sold =
        new Known(
            model.manufacturer(),
            model.productLine(),
            model.name(),
            model.type(),
            model.diameterInches());
    Likeness.between(cymbal, sold)
        .ifPresent(likeness ->
            found.add(new Similar(title, price, MARKET.currency(), day, grade, likeness, true)));
  }
}
