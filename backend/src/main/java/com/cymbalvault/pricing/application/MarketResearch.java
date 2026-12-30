package com.cymbalvault.pricing.application;

import com.cymbalvault.aiingestion.api.MarketSearch;
import com.cymbalvault.aiingestion.api.MarketSearch.Offer;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketPrice;
import com.cymbalvault.pricing.domain.MarketPrice.Origin;
import com.cymbalvault.pricing.domain.MarketSearchRepository;
import com.cymbalvault.pricing.domain.MarketSearchRun;
import com.cymbalvault.pricing.domain.ModelIdentity;
import com.cymbalvault.pricing.domain.PriceKind;
import com.cymbalvault.pricing.domain.SuggestionRepository;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.ConflictException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Has the second-hand market searched for a model, and keeps what was found as evidence. */
@Service
@Transactional
public class MarketResearch {

  /** The only market that is searched. */
  static final Market MARKET = Market.MEXICO;

  static final String TOPIC = "pricing.search-market";

  /**
   * @param available false when no provider is set up
   * @param finishedAt of the latest search, or null
   */
  public record ResearchView(
      boolean available, boolean searching, Instant finishedAt, boolean failed, int found) {}

  private final MarketSearchRepository searches;
  private final SuggestionRepository suggestions;
  private final MarketSearch web;
  private final Outbox outbox;
  private final Clock clock;

  MarketResearch(
      MarketSearchRepository searches,
      SuggestionRepository suggestions,
      MarketSearch web,
      Outbox outbox,
      Clock clock) {
    this.searches = searches;
    this.suggestions = suggestions;
    this.web = web;
    this.outbox = outbox;
    this.clock = clock;
  }

  /**
   * Does nothing if the model was searched for lately.
   *
   * @param cymbalId the cymbal, or its draft
   */
  void searchIfNew(UUID cymbalId, ModelIdentity model) {
    if (web.available() && latest(model).filter(each -> each.recent(clock.instant())).isEmpty()) {
      start(cymbalId, model, false);
    }
  }

  /** Because the owner wants to know. Joins a search that is going on. */
  void search(UUID cymbalId, ModelIdentity model) {
    if (!web.available()) {
      throw new ConflictException("search_unavailable", "Searching the web is not set up");
    }
    start(cymbalId, model, true);
  }

  private void start(UUID cymbalId, ModelIdentity model, boolean asked) {
    MarketSearchRun search =
        new MarketSearchRun(
            UUID.randomUUID(),
            cymbalId,
            model,
            MARKET,
            asked,
            clock.instant(),
            null,
            false,
            0,
            true);
    if (searches.start(search)) {
      outbox.add(TOPIC, search.id());
    }
  }

  @Transactional(readOnly = true)
  public ResearchView of(ModelIdentity model) {
    Optional<MarketSearchRun> latest = latest(model);
    return new ResearchView(
        web.available(),
        latest.filter(MarketSearchRun::running).isPresent(),
        latest.map(MarketSearchRun::finishedAt).orElse(null),
        latest.filter(MarketSearchRun::failed).isPresent(),
        latest.map(MarketSearchRun::found).orElse(0));
  }

  /** Whether the owner had the market searched for this very cymbal after that time. */
  @Transactional(readOnly = true)
  boolean askedAfter(UUID cymbalId, ModelIdentity model, Instant time) {
    return latest(model)
        .filter(each -> !each.running() && !each.failed() && each.asked())
        .filter(each -> each.cymbalId().equals(cymbalId) && each.requestedAt().isAfter(time))
        .isPresent();
  }

  /** Keeps what was found. Whatever is of the model may get another price now. */
  void finish(MarketSearchRun search, List<Offer> offers) {
    Instant now = clock.instant();
    LocalDate today = LocalDate.ofInstant(now, ZoneId.of("America/Mexico_City"));
    int found =
        suggestions.replaceFound(
            search.model().key(),
            offers.stream().map(each -> price(search, each, today, now)).toList());
    searches.finish(search.id(), now, false, found);
  }

  void fail(UUID searchId) {
    searches.finish(searchId, clock.instant(), true, 0);
  }

  /** Nobody can tell from a page whether something was really sold, so every price is an offer. */
  private static MarketPrice price(
      MarketSearchRun search, Offer offer, LocalDate today, Instant now) {
    return new MarketPrice(
        UUID.randomUUID(),
        search.cymbalId(),
        search.model().key(),
        offer.sameModel() ? Origin.WEB : Origin.WEB_SIMILAR,
        search.market(),
        offer.used() ? PriceKind.ASKED : PriceKind.NEW,
        offer.title(),
        offer.url(),
        offer.price(),
        offer.grade(),
        offer.offered(),
        offer.place(),
        today,
        now);
  }

  private Optional<MarketSearchRun> latest(ModelIdentity model) {
    return searches.latest(model.key(), MARKET);
  }
}
