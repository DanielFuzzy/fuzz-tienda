package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.Capability;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.ProviderDescription;
import com.cymbalvault.marketwatch.application.ScoutQueries.OfferFilter;
import com.cymbalvault.marketwatch.application.ScoutQueries.OfferRow;
import com.cymbalvault.marketwatch.application.ScoutViews.OfferDetail;
import com.cymbalvault.marketwatch.application.ScoutViews.OfferView;
import com.cymbalvault.marketwatch.domain.Decision;
import com.cymbalvault.marketwatch.domain.DecisionAction;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.marketwatch.domain.Purchase;
import com.cymbalvault.marketwatch.domain.Review;
import com.cymbalvault.marketwatch.domain.ReviewState;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.PageResult;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The inbox of finds and the owner's decisions on them. Deciding never buys, bids, writes to a
 * seller or registers anything in the vault.
 */
@Service
public class OfferService {

  /** What the inbox can show. */
  public enum Shelf {
    NEW,
    SAVED,
    CONTACTED,
    PURCHASED,
    DISMISSED,
    UNAVAILABLE,
    /** Older than the provider allows to show, until checked again. */
    STALE,
    ALL
  }

  private static final int MOST_PER_PAGE = 100;

  private final ScoutQueries queries;
  private final OfferRepository offers;
  private final ProviderRegistry providers;
  private final OfferChecks checks;
  private final DomainEventPublisher events;
  private final Clock clock;

  OfferService(
      ScoutQueries queries,
      OfferRepository offers,
      ProviderRegistry providers,
      OfferChecks checks,
      DomainEventPublisher events,
      Clock clock) {
    this.queries = queries;
    this.offers = offers;
    this.providers = providers;
    this.checks = checks;
    this.events = events;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PageResult<OfferView> offers(
      Shelf shelf, String provider, UUID definitionId, String text, int page, int size) {
    Instant now = clock.instant();
    Shelf chosen = shelf == null ? Shelf.NEW : shelf;
    ReviewState state =
        switch (chosen) {
          case NEW -> ReviewState.NEW;
          case SAVED -> ReviewState.SAVED;
          case CONTACTED -> ReviewState.CONTACTED;
          case PURCHASED -> ReviewState.PURCHASED;
          case DISMISSED -> ReviewState.DISMISSED;
          default -> null;
        };
    Map<String, Instant> staleBefore = new HashMap<>();
    if (chosen == Shelf.STALE) {
      for (DiscoveryProvider p : providers.all()) {
        staleBefore.put(p.describe().key(), now.minus(p.describe().policy().freshness()));
      }
    }
    String words = text == null || text.isBlank() ? null : text.strip();
    PageResult<OfferRow> rows =
        queries.offers(
            new OfferFilter(
                state, chosen == Shelf.UNAVAILABLE, staleBefore, provider, definitionId, words),
            Math.max(0, page),
            Math.clamp(size, 1, MOST_PER_PAGE));
    return new PageResult<>(
        rows.items().stream().map(row -> view(row, now)).toList(),
        rows.total(),
        rows.page(),
        rows.size());
  }

  @Transactional(readOnly = true)
  public OfferDetail offer(UUID id) {
    OfferRow row = queries.offer(id).orElseThrow(OfferService::noOffer);
    return new OfferDetail(
        view(row, clock.instant()),
        queries.snapshots(id),
        queries.sightings(id),
        queries.decisions(id));
  }

  @Transactional
  public void decide(UUID offerId, long version, DecisionAction action, String reason) {
    if (action == null) {
      throw new RuleViolationException(
          "scout_decision_required", "Choose what to do with the offer");
    }
    Instant now = clock.instant();
    Review review = current(offerId, version);
    Decision decision = Decision.of(offerId, action, reason, now);
    offers.update(review.decide(action, now));
    offers.add(decision);
    if (action == DecisionAction.PURCHASE) {
      OfferRow row = queries.offer(offerId).orElseThrow(OfferService::noOffer);
      events.publishEventsOf(new Purchase(row.offer(), now));
    }
  }

  @Transactional
  public void note(UUID offerId, long version, String note) {
    Review review = current(offerId, version);
    offers.update(review.write(note, clock.instant()));
  }

  /** Asks the provider at once. Fails with a clear message when it can't. */
  public void refresh(UUID offerId) {
    try {
      checks.check(offerId);
    } catch (ProviderException e) {
      throw new RuleViolationException(e.code(), e.getMessage());
    }
  }

  private Review current(UUID offerId, long version) {
    Review review = offers.review(offerId).orElseThrow(OfferService::noOffer);
    if (review.version() != version) {
      throw new ConflictException(
          "scout_changed", "This was changed in the meantime. Reload the page");
    }
    return review;
  }

  private OfferView view(OfferRow row, Instant now) {
    DiscoveryProvider provider = providers.find(row.offer().provider()).orElse(null);
    ProviderDescription description = provider == null ? null : provider.describe();
    boolean canRefresh =
        provider != null
            && provider.connection().ready()
            && description.capabilities().contains(Capability.ITEM_DETAILS)
            && row.offer().listing() != null;
    return Mapping.offer(row, description, canRefresh, now);
  }

  private static NotFoundException noOffer() {
    return new NotFoundException("scout_offer_unknown", "Unknown offer");
  }
}
