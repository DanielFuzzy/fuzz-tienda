package com.cymbalvault.pricing.application;

import com.cymbalvault.collection.api.CymbalDescriptions;
import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.pricing.application.MarketResearch.ResearchView;
import com.cymbalvault.pricing.application.PricingViews.MarketView;
import com.cymbalvault.pricing.domain.Evidence;
import com.cymbalvault.pricing.domain.Evidence.Source;
import com.cymbalvault.pricing.domain.Evidence.Use;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketPrice;
import com.cymbalvault.pricing.domain.MarketPrice.Origin;
import com.cymbalvault.pricing.domain.PastSaleRepository;
import com.cymbalvault.pricing.domain.PriceDecision;
import com.cymbalvault.pricing.domain.PriceKind;
import com.cymbalvault.pricing.domain.PriceMethod;
import com.cymbalvault.pricing.domain.PriceSuggestion;
import com.cymbalvault.pricing.domain.PriceSuggestion.Inputs;
import com.cymbalvault.pricing.domain.SuggestionRepository;
import com.cymbalvault.sales.api.SalePrices;
import com.cymbalvault.sales.api.SalePrices.Offer;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.valuation.api.ListingEvidence;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suggests what to ask for a cymbal in a market. It changes no listing: the owner accepts, changes
 * or rejects the price, and puts it into a listing.
 */
@Service
public class SuggestionService {

  /**
   * @param decision null while the owner hasn't decided
   */
  public record SuggestionView(PriceSuggestion suggestion, PriceDecision decision) {}

  /**
   * @param prices entered for this cymbal or for another one of the model
   * @param suggestions the latest first
   * @param research null for a market that is never searched
   */
  public record MarketSuggestions(
      Market market,
      String currency,
      List<MarketPrice> prices,
      List<SuggestionView> suggestions,
      ResearchView research) {}

  /**
   * A suggestion the owner hasn't decided on. It has no price when there was too little evidence.
   *
   * @param searching whether the market is being searched, so that a better one may follow
   */
  public record WaitingView(
      UUID cymbalId,
      String cymbalName,
      String currency,
      PriceSuggestion suggestion,
      boolean searching) {}

  private final SuggestionRepository suggestions;
  private final PastSaleRepository pastSales;
  private final PricingService pricing;
  private final CymbalDirectory cymbals;
  private final CymbalDescriptions descriptions;
  private final SalePrices sales;
  private final ListingEvidence valuations;
  private final MarketResearch research;
  private final Clock clock;

  SuggestionService(
      SuggestionRepository suggestions,
      PastSaleRepository pastSales,
      PricingService pricing,
      CymbalDirectory cymbals,
      CymbalDescriptions descriptions,
      SalePrices sales,
      ListingEvidence valuations,
      MarketResearch research,
      Clock clock) {
    this.suggestions = suggestions;
    this.pastSales = pastSales;
    this.pricing = pricing;
    this.cymbals = cymbals;
    this.descriptions = descriptions;
    this.sales = sales;
    this.valuations = valuations;
    this.research = research;
    this.clock = clock;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<MarketSuggestions> ofCymbal(UUID cymbalId) {
    require(cymbalId);
    List<MarketPrice> prices = suggestions.pricesFor(ids(cymbals.sameModel(cymbalId)));
    List<PriceSuggestion> made = suggestions.suggestionsFor(cymbalId);
    Map<UUID, PriceDecision> decisions = suggestions.decisionsFor(cymbalId);
    return Stream.of(Market.values())
        .map(market ->
            new MarketSuggestions(
                market,
                market.currency(),
                prices.stream().filter(each -> each.market() == market).toList(),
                made.stream()
                    .filter(each -> each.market() == market)
                    .map(each -> new SuggestionView(each, decisions.get(each.id())))
                    .toList(),
                market == MarketResearch.MARKET ? research.of(cymbalId) : null))
        .toList();
  }

  public UUID enter(
      UUID cymbalId,
      Market market,
      PriceKind kind,
      String title,
      String url,
      BigDecimal price,
      String grade,
      LocalDate seenOn) {
    require(cymbalId);
    if (grade != null && !descriptions.grades().contains(grade)) {
      throw new RuleViolationException("grade_unknown", "This condition does not exist");
    }
    MarketPrice entered =
        new MarketPrice(
            UUID.randomUUID(),
            cymbalId,
            Origin.ENTERED,
            market,
            kind,
            title,
            url,
            price,
            grade,
            seenOn,
            clock.instant());
    suggestions.add(entered);
    return entered.id();
  }

  public void removePrice(UUID id) {
    if (!suggestions.removePrice(id, clock.instant())) {
      throw new NotFoundException("price_not_found", "Price not found");
    }
  }

  /** Always a new suggestion, also when nothing has changed or there is too little evidence. */
  public UUID suggest(UUID cymbalId, Market market) {
    if (require(cymbalId).archived()) {
      throw new ConflictException("cymbal_archived", "This cymbal is archived");
    }
    PriceSuggestion suggestion = workOut(cymbalId, market);
    searchWithoutPrice(suggestion);
    suggestions.add(suggestion);
    return suggestion.id();
  }

  /** Finds prices on the web. A new suggestion follows by itself if that changes anything. */
  public void searchMarket(UUID cymbalId) {
    if (require(cymbalId).archived()) {
      throw new ConflictException("cymbal_archived", "This cymbal is archived");
    }
    research.search(cymbalId);
  }

  /** Before the suggestion is stored, so that nobody sees one without a price and no search. */
  private void searchWithoutPrice(PriceSuggestion suggestion) {
    if (!suggestion.hasPrice() && suggestion.market() == MarketResearch.MARKET) {
      research.searchIfNew(suggestion.cymbalId());
    }
  }

  /** Without being asked: only until the owner has decided, and only when it says something new. */
  void suggestAutomatically(UUID cymbalId) {
    if (cymbals.find(cymbalId).filter(each -> !each.archived()).isEmpty()) {
      return;
    }
    List<PriceSuggestion> made = suggestions.suggestionsFor(cymbalId);
    Map<UUID, PriceDecision> decisions = suggestions.decisionsFor(cymbalId);
    for (Market market : Market.values()) {
      PriceSuggestion latest =
          made.stream().filter(each -> each.market() == market).findFirst().orElse(null);
      PriceDecision decision = latest == null ? null : decisions.get(latest.id());
      boolean askedAgain =
          decision != null
              && market == MarketResearch.MARKET
              && research.askedAfter(cymbalId, decision.decidedAt());
      if (decision != null && !askedAgain) {
        continue;
      }
      PriceSuggestion suggestion = workOut(cymbalId, market);
      searchWithoutPrice(suggestion);
      if (latest == null || !suggestion.repeats(latest)) {
        suggestions.add(suggestion);
      }
    }
  }

  /** What the owner can decide on, for cymbals that are still there to be sold. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<WaitingView> waiting() {
    List<PriceSuggestion> undecided = suggestions.undecided();
    Map<UUID, CymbalReference> found =
        cymbals.findAll(undecided.stream().map(PriceSuggestion::cymbalId).distinct().toList());
    return undecided.stream()
        .filter(each -> {
          CymbalReference cymbal = found.get(each.cymbalId());
          return cymbal != null && !cymbal.archived() && sales.sold(cymbal.id()).isEmpty();
        })
        .map(each ->
            new WaitingView(
                each.cymbalId(),
                found.get(each.cymbalId()).displayName(),
                each.market().currency(),
                each,
                each.market() == MarketResearch.MARKET && research.of(each.cymbalId()).searching()))
        .toList();
  }

  private PriceSuggestion workOut(UUID cymbalId, Market market) {
    List<CymbalReference> sameModel = cymbals.sameModel(cymbalId);
    return new PriceMethod(descriptions.grades())
        .suggest(
            cymbalId,
            market,
            evidence(cymbalId, sameModel, market),
            inputs(cymbalId, market, sameModel),
            clock.instant());
  }

  public void decide(UUID suggestionId, PriceDecision.Kind kind, BigDecimal price) {
    PriceSuggestion suggestion =
        suggestions
            .find(suggestionId)
            .orElseThrow(
                () -> new NotFoundException("suggestion_not_found", "Suggestion not found"));
    if (!suggestions.add(PriceDecision.on(suggestion, kind, price, clock.instant()))) {
      throw new ConflictException("already_decided", "You have already decided on this suggestion");
    }
  }

  private Inputs inputs(UUID cymbalId, Market market, List<CymbalReference> sameModel) {
    Condition condition = descriptions.condition(cymbalId).orElse(null);
    List<CymbalReference> others =
        sameModel.stream().filter(each -> !each.archived() && !each.id().equals(cymbalId)).toList();
    MarketView figures =
        pricing.ofCymbal(cymbalId).markets().stream()
            .filter(each -> each.market() == market)
            .findFirst()
            .orElseThrow();
    Offer offer =
        sales
            .offer(cymbalId)
            .filter(each -> each.price().currency().equals(market.currency()))
            .orElse(null);
    return new Inputs(
        condition == null ? null : condition.grade(),
        condition == null ? 0 : condition.damage().size(),
        others.size(),
        (int) others.stream().filter(each -> sales.offer(each.id()).isPresent()).count(),
        offer == null ? null : offer.price().amount(),
        offer == null ? null : offer.since(),
        amount(figures.cost().total()),
        amount(figures.lowestPrice()));
  }

  /** Only prices in the currency of the market. None is ever converted. */
  private List<Evidence> evidence(UUID cymbalId, List<CymbalReference> sameModel, Market market) {
    List<Evidence> found = new ArrayList<>();
    for (CymbalReference each : sameModel) {
      String grade = descriptions.condition(each.id()).map(Condition::grade).orElse(null);
      sales.sold(each.id()).stream()
          .filter(sold -> sold.price().currency().equals(market.currency()))
          .map(sold ->
              new Evidence(
                  Source.OWN_SALE,
                  PriceKind.SOLD,
                  each.displayName(),
                  null,
                  sold.price().amount(),
                  grade,
                  sold.soldOn(),
                  Use.COUNTED))
          .forEach(found::add);
    }
    cymbals.modelOf(cymbalId).map(pastSales::ofModel).orElse(List.of()).stream()
        .filter(each -> each.market() == market)
        .map(each ->
            new Evidence(
                Source.OWN_SALE,
                PriceKind.SOLD,
                each.title(),
                null,
                each.price(),
                each.grade(),
                each.soldOn(),
                Use.COUNTED))
        .forEach(found::add);
    suggestions.pricesFor(ids(sameModel)).stream()
        .filter(each -> each.market() == market)
        .map(each ->
            new Evidence(
                source(each.origin()),
                each.kind(),
                each.title(),
                each.url(),
                each.price(),
                each.grade(),
                each.seenOn(),
                Use.COUNTED))
        .forEach(found::add);
    valuations.listingsFor(ids(sameModel)).stream()
        .filter(each ->
            each.price().currency().equals(market.currency()) && each.price().amount().signum() > 0)
        .map(each ->
            new Evidence(
                Source.VALUATION,
                each.sold() ? PriceKind.SOLD : PriceKind.ASKED,
                each.title(),
                each.url(),
                each.price().amount(),
                null,
                each.seenOn(),
                Use.COUNTED))
        .forEach(found::add);
    return found;
  }

  private static Source source(Origin origin) {
    return switch (origin) {
      case ENTERED -> Source.ENTERED;
      case WEB -> Source.WEB;
      case WEB_SIMILAR -> Source.WEB_SIMILAR;
    };
  }

  private CymbalReference require(UUID cymbalId) {
    return cymbals
        .find(cymbalId)
        .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
  }

  private static List<UUID> ids(List<CymbalReference> cymbals) {
    return cymbals.stream().map(CymbalReference::id).toList();
  }

  private static BigDecimal amount(Money money) {
    return money == null ? null : money.amount();
  }
}
