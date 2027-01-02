package com.cymbalvault.pricing.application;

import com.cymbalvault.collection.api.CymbalDescriptions;
import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDescriptions.Description;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.collection.api.SellingPrices;
import com.cymbalvault.pricing.application.MarketResearch.ResearchView;
import com.cymbalvault.pricing.application.PricingViews.MarketView;
import com.cymbalvault.pricing.application.PricingViews.TotalCost;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.ModelIdentity;
import com.cymbalvault.pricing.domain.PriceDecision;
import com.cymbalvault.pricing.domain.PriceDecision.Kind;
import com.cymbalvault.pricing.domain.PriceDraft;
import com.cymbalvault.pricing.domain.PriceDraftRepository;
import com.cymbalvault.pricing.domain.PriceSuggestion;
import com.cymbalvault.pricing.domain.PriceSuggestion.Inputs;
import com.cymbalvault.pricing.domain.Profit;
import com.cymbalvault.pricing.domain.SuggestionRepository;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The selling price of a cymbal before it is registered: worked out by the same rules, from the
 * same evidence and the same searches as that of a registered one. The owner has to approve a
 * price, and without that no cymbal is registered.
 */
@Service
public class DraftPriceService implements OutboxHandler, SellingPrices {

  static final String TOPIC = "pricing.estimate-draft";

  private static final Logger log = LoggerFactory.getLogger(DraftPriceService.class);

  /** The owner sells here. A price for another market can follow once it is registered. */
  private static final Market MARKET = MarketResearch.MARKET;

  /**
   * @param suggestion the latest one. It has no price while there is too little evidence
   * @param decision what the owner made of it, or null
   * @param approvedBefore what the owner approved before the model or the condition changed, or
   *     null
   * @param profit at the approved or else the suggested price, or null while the cost is unknown
   */
  public record DraftPriceView(
      String currency,
      PriceSuggestion suggestion,
      PriceDecision decision,
      BigDecimal approvedBefore,
      ResearchView research,
      TotalCost cost,
      Profit profit) {}

  /** What was described last, and its price as it stands. */
  public record KnownDraft(PriceDraft draft, DraftPriceView price) {}

  private final PriceDraftRepository drafts;
  private final SuggestionRepository suggestions;
  private final SuggestionService registered;
  private final MarketEvidence evidence;
  private final MarketResearch research;
  private final PricingService pricing;
  private final CymbalDirectory cymbals;
  private final CymbalDescriptions descriptions;
  private final Outbox outbox;
  private final Clock clock;

  DraftPriceService(
      PriceDraftRepository drafts,
      SuggestionRepository suggestions,
      SuggestionService registered,
      MarketEvidence evidence,
      MarketResearch research,
      PricingService pricing,
      CymbalDirectory cymbals,
      CymbalDescriptions descriptions,
      Outbox outbox,
      Clock clock) {
    this.drafts = drafts;
    this.suggestions = suggestions;
    this.registered = registered;
    this.evidence = evidence;
    this.research = research;
    this.pricing = pricing;
    this.cymbals = cymbals;
    this.descriptions = descriptions;
    this.outbox = outbox;
    this.clock = clock;
  }

  /** The photos were read. Joins the caller's transaction, and works on it afterwards. */
  @Transactional
  public void prepare(PriceDraft draft) {
    drafts.save(draft, clock.instant());
    outbox.add(TOPIC, draft.id());
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  @Transactional
  public void handle(UUID draftId) {
    drafts.lock(draftId).ifPresent(this::estimate);
  }

  @Override
  public void giveUp(UUID draftId) {
    log.warn("Gave up suggesting a price for draft {}", draftId);
  }

  /**
   * What is known about the cymbal now. Has the market searched if that wasn't done lately for this
   * model, and suggests another price if the model, its condition or the evidence have changed.
   * Safe to repeat: asking again for the same costs nothing.
   */
  @Transactional
  public void describe(PriceDraft draft) {
    if (draft.grade() != null && !descriptions.grades().contains(draft.grade())) {
      throw new RuleViolationException("grade_unknown", "This condition does not exist");
    }
    if (!cymbals.types().contains(draft.model().type())) {
      throw new RuleViolationException("type_unknown", "This type of cymbal does not exist");
    }
    if (!drafts.find(draft.id()).equals(Optional.of(draft))) {
      drafts.save(draft, clock.instant());
    }
    drafts.lock(draft.id()).ifPresent(this::estimate);
  }

  /** The search comes first, so that nobody sees a missing price and no search. */
  private void estimate(PriceDraft draft) {
    research.searchIfNew(draft.id(), draft.model());
    suggest(draft);
  }

  /** The market was searched for this model. */
  void suggestForModel(ModelIdentity model) {
    drafts.ofModel(model.key()).stream()
        .flatMap(id -> drafts.lock(id).stream())
        .filter(draft -> draft.model().key().equals(model.key()))
        .forEach(this::suggest);
  }

  /**
   * An approved price stays, whatever the market says. Only another model or condition asks for
   * another decision, or a search that the owner started after the last one.
   */
  private void suggest(PriceDraft draft) {
    PriceSuggestion latest = latest(draft.id()).orElse(null);
    PriceDecision decision = latest == null ? null : decisionOn(latest);
    boolean settled =
        decision != null
            && draft.fits(latest.inputs())
            && !research.askedAfter(draft.id(), draft.model(), decision.decidedAt());
    if (settled) {
      return;
    }
    PriceSuggestion suggestion = workOut(draft);
    if (latest == null || !suggestion.repeats(latest)) {
      suggestions.add(suggestion);
    }
  }

  private PriceSuggestion workOut(PriceDraft draft) {
    List<CymbalReference> others =
        evidence.owned(draft.model()).stream().filter(each -> !each.archived()).toList();
    MarketView figures = pricing.ofDraft(draft.paid(), MARKET);
    return evidence.suggest(
        draft.id(),
        draft.model(),
        MARKET,
        new Inputs(
            draft.model().key(),
            draft.grade(),
            draft.defects(),
            others.size(),
            evidence.forSale(others),
            null,
            null,
            amount(figures.cost().total()),
            amount(figures.lowestPrice()),
            pricing.usedPercent(MARKET)),
        clock.instant());
  }

  /** Not read-only, because the rate of a day is kept when it is needed for the first time. */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public DraftPriceView view(UUID draftId) {
    PriceDraft draft = require(drafts.find(draftId));
    List<PriceSuggestion> made = suggestions.suggestionsFor(draftId);
    if (made.isEmpty()) {
      throw notFound();
    }
    PriceSuggestion latest = made.getFirst();
    Map<UUID, PriceDecision> decisions = suggestions.decisionsFor(draftId);
    PriceDecision decision = decisions.get(latest.id());
    BigDecimal price =
        decision != null && decision.approved() != null ? decision.approved() : latest.price();
    return new DraftPriceView(
        MARKET.currency(),
        latest,
        decision,
        decision != null
            ? null
            : made.stream()
                .map(each -> decisions.get(each.id()))
                .filter(Objects::nonNull)
                .map(PriceDecision::approved)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null),
        research.of(draft.model()),
        pricing.ofDraft(draft.paid(), MARKET).cost(),
        price == null ? null : profit(draft, price).orElse(null));
  }

  /** Starts nothing, so looking costs nothing. Empty while nobody has described it. */
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public Optional<KnownDraft> known(UUID draftId) {
    return drafts
        .find(draftId)
        .filter(_ -> latest(draftId).isPresent())
        .map(draft -> new KnownDraft(draft, view(draftId)));
  }

  /** What another price would leave. Empty while the cost is unknown. Nothing is saved. */
  @Transactional
  public Optional<Profit> tryOut(UUID draftId, BigDecimal price) {
    return profit(require(drafts.find(draftId)), requirePrice(price));
  }

  private Optional<Profit> profit(PriceDraft draft, BigDecimal price) {
    return pricing.tryOut(draft.paid(), new Money(price, MARKET.currency()));
  }

  /** Because the owner wants to know what the market says now. */
  @Transactional
  public void search(UUID draftId) {
    research.search(draftId, require(drafts.find(draftId)).model());
  }

  /**
   * What the owner decided. It can be changed until the cymbal is registered.
   *
   * @param price what the owner wants to ask, or null to reject the suggested price
   */
  @Transactional
  public void decide(UUID draftId, BigDecimal price) {
    require(drafts.lock(draftId));
    PriceSuggestion latest = latest(draftId).orElseThrow(DraftPriceService::notFound);
    suggestions.replace(decisionOn(latest, price));
  }

  private PriceDecision decisionOn(PriceSuggestion suggestion, BigDecimal price) {
    Kind kind =
        price == null
            ? Kind.REJECTED
            : suggestion.hasPrice() && price.compareTo(suggestion.price()) == 0
                ? Kind.ACCEPTED
                : Kind.CHANGED;
    return PriceDecision.on(suggestion, kind, price, clock.instant());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void adopt(UUID draftId, UUID cymbalId) {
    Optional<PriceDraft> draft = drafts.lock(draftId);
    PriceSuggestion latest = latest(draftId).orElse(null);
    PriceDecision decision = latest == null ? null : decisionOn(latest);
    if (draft.isEmpty() || decision == null || decision.approved() == null) {
      throw new RuleViolationException("price_missing", "Approve a selling price first");
    }
    Description known = descriptions.describe(cymbalId).orElseThrow();
    Optional<Condition> condition = descriptions.condition(cymbalId);
    PriceDraft as =
        new PriceDraft(
            draftId,
            new ModelIdentity(
                known.manufacturer(),
                known.productLine(),
                known.model(),
                known.type(),
                known.diameterInches()),
            condition.map(Condition::grade).orElse(null),
            condition.map(each -> each.damage().size()).orElse(0),
            null);
    if (!as.fits(latest.inputs())) {
      throw new ConflictException(
          "price_outdated",
          "The model or its condition has changed since you approved the price. Approve it again");
    }
    drafts.hand(draftId, cymbalId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void approve(UUID cymbalId, BigDecimal pesos) {
    requirePrice(pesos);
    PriceSuggestion suggestion = registered.workOut(cymbalId, MARKET);
    suggestions.add(suggestion);
    suggestions.add(decisionOn(suggestion, pesos));
  }

  private Optional<PriceSuggestion> latest(UUID draftId) {
    return suggestions.suggestionsFor(draftId).stream().findFirst();
  }

  private PriceDecision decisionOn(PriceSuggestion suggestion) {
    return suggestions.decisionsFor(suggestion.cymbalId()).get(suggestion.id());
  }

  private static BigDecimal requirePrice(BigDecimal price) {
    if (price == null || price.signum() <= 0) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
    return price;
  }

  private static PriceDraft require(Optional<PriceDraft> draft) {
    return draft.orElseThrow(DraftPriceService::notFound);
  }

  private static NotFoundException notFound() {
    return new NotFoundException("draft_price_not_found", "Nothing is known about this draft yet");
  }

  private static BigDecimal amount(Money money) {
    return money == null ? null : money.amount();
  }
}
