package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.api.FindPurchases;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.Capability;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.ProviderDescription;
import com.cymbalvault.marketwatch.application.ScoutQueries.OfferFilter;
import com.cymbalvault.marketwatch.application.ScoutQueries.OfferRow;
import com.cymbalvault.marketwatch.application.ScoutViews.OfferDetail;
import com.cymbalvault.marketwatch.application.ScoutViews.OfferView;
import com.cymbalvault.marketwatch.application.ScoutViews.QuoteView;
import com.cymbalvault.marketwatch.application.ScoutViews.VerdictsView;
import com.cymbalvault.marketwatch.domain.CymbalReading;
import com.cymbalvault.marketwatch.domain.CymbalTitle;
import com.cymbalvault.marketwatch.domain.Decision;
import com.cymbalvault.marketwatch.domain.DecisionAction;
import com.cymbalvault.marketwatch.domain.ItemDetails;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.marketwatch.domain.Proposal;
import com.cymbalvault.marketwatch.domain.Purchase;
import com.cymbalvault.marketwatch.domain.QuoteCorrection;
import com.cymbalvault.marketwatch.domain.Review;
import com.cymbalvault.marketwatch.domain.ReviewState;
import com.cymbalvault.marketwatch.domain.ScreeningRepository;
import com.cymbalvault.marketwatch.domain.Verdict;
import com.cymbalvault.marketwatch.domain.VerdictReason;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.PageResult;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The inbox of finds and the owner's decisions on them. Deciding never buys, bids, writes to a
 * seller or registers anything in the vault.
 */
@Service
public class ScoutInbox implements FindPurchases {

  private static final Logger log = LoggerFactory.getLogger(ScoutInbox.class);

  /** What the inbox can show. */
  public enum Shelf {
    NEW,
    /** Taken for no cymbal, or with a word the owner leaves out, until brought back. */
    SET_ASIDE,
    SAVED,
    CONTACTED,
    PURCHASED,
    DISMISSED,
    GOOD_DEALS,
    NOT_DEALS,
    /** With an offer that the owner sent. */
    OFFERED,
    UNAVAILABLE,
    /** Older than the provider allows to show, until checked again. */
    STALE,
    ALL
  }

  /** What the owner says about a deal. */
  public record VerdictCommand(
      boolean good, Set<VerdictReason> reasons, String item, BigDecimal most, String currency) {}

  /** What the owner says about the quote of a find. Empty fields count as estimated again. */
  public record CorrectionCommand(
      BigDecimal diameterInches,
      Integer grams,
      BigDecimal boxLength,
      BigDecimal boxWidth,
      BigDecimal boxHeight,
      String madeIn) {}

  /** A cymbal that is no find, as the owner describes it, to work out what it costs delivered. */
  public record DescribedCymbal(
      BigDecimal price,
      String currency,
      BigDecimal shipping,
      Boolean auction,
      String itemCountry,
      String brand,
      String model,
      String type,
      BigDecimal diameterInches,
      Integer grams,
      BigDecimal boxLength,
      BigDecimal boxWidth,
      BigDecimal boxHeight,
      String madeIn) {}

  private static final int MOST_PER_PAGE = 100;

  private final ScoutQueries queries;
  private final OfferRepository offers;
  private final ScreeningRepository screenings;
  private final ProviderRegistry providers;
  private final OfferChecks checks;
  private final DomainEventPublisher events;
  private final DeliveredCosts costs;
  private final Clock clock;

  ScoutInbox(
      ScoutQueries queries,
      OfferRepository offers,
      ScreeningRepository screenings,
      ProviderRegistry providers,
      OfferChecks checks,
      DomainEventPublisher events,
      DeliveredCosts costs,
      Clock clock) {
    this.queries = queries;
    this.offers = offers;
    this.screenings = screenings;
    this.providers = providers;
    this.checks = checks;
    this.events = events;
    this.costs = costs;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PageResult<OfferView> offers(
      Shelf shelf,
      boolean onlyCymbals,
      String provider,
      UUID definitionId,
      String text,
      int page,
      int size) {
    Instant now = clock.instant();
    Shelf chosen = shelf == null ? Shelf.NEW : shelf;
    ReviewState state =
        switch (chosen) {
          case NEW, SET_ASIDE -> ReviewState.NEW;
          case SAVED -> ReviewState.SAVED;
          case CONTACTED -> ReviewState.CONTACTED;
          case PURCHASED -> ReviewState.PURCHASED;
          case DISMISSED -> ReviewState.DISMISSED;
          default -> null;
        };
    Boolean good =
        chosen == Shelf.GOOD_DEALS
            ? Boolean.TRUE
            : chosen == Shelf.NOT_DEALS ? Boolean.FALSE : null;
    Boolean setAside =
        chosen == Shelf.SET_ASIDE ? Boolean.TRUE : chosen == Shelf.NEW ? Boolean.FALSE : null;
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
                state,
                setAside,
                onlyCymbals,
                good,
                chosen == Shelf.OFFERED,
                chosen == Shelf.UNAVAILABLE,
                staleBefore,
                provider,
                definitionId,
                words),
            Math.max(0, page),
            Math.clamp(size, 1, MOST_PER_PAGE));
    DeliveredCosts.Memo memo = new DeliveredCosts.Memo();
    return new PageResult<>(
        rows.items().stream().map(row -> view(row, now, memo)).toList(),
        rows.total(),
        rows.page(),
        rows.size());
  }

  @Transactional(readOnly = true)
  public OfferDetail offer(UUID id) {
    OfferRow row = queries.offer(id).orElseThrow(ScoutInbox::noOffer);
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
    if (action.isVerdict()) {
      throw new RuleViolationException(
          "scout_verdict_apart", "Say whether it is a good deal with its own buttons");
    }
    if (action.isAboutProposal()) {
      throw new RuleViolationException("scout_offer_apart", "An offer has its own buttons");
    }
    Instant now = clock.instant();
    Review review = current(offerId, version);
    Decision decision = Decision.of(offerId, action, reason, now);
    offers.update(review.decide(action, now));
    offers.add(decision);
    if (action == DecisionAction.PURCHASE) {
      OfferRow row = queries.offer(offerId).orElseThrow(ScoutInbox::noOffer);
      events.publishEventsOf(new Purchase(row.offer(), now));
    }
  }

  @Override
  @Transactional
  public void bought(UUID offerId) {
    Review review = offers.review(offerId).orElseThrow(ScoutInbox::noOffer);
    if (review.state() != ReviewState.PURCHASED) {
      decide(offerId, review.version(), DecisionAction.PURCHASE, null);
    }
  }

  /**
   * Keeps whether the owner finds the offer a good deal, and why. Judging again replaces the
   * verdict; the list of decisions grows only when the owner changes sides.
   */
  @Transactional
  public OfferView judge(UUID offerId, long version, VerdictCommand command) {
    Instant now = clock.instant();
    Review review = current(offerId, version);
    Verdict verdict =
        new Verdict(
            command.good(),
            command.reasons(),
            command.item(),
            command.most(),
            command.currency(),
            now);
    offers.update(review.judge(verdict));
    if (review.verdict() == null || review.verdict().good() != verdict.good()) {
      DecisionAction side = verdict.good() ? DecisionAction.GOOD_DEAL : DecisionAction.NOT_A_DEAL;
      offers.add(Decision.of(offerId, side, null, now));
    }
    return view(queries.offer(offerId).orElseThrow(ScoutInbox::noOffer), now);
  }

  @Transactional(readOnly = true)
  public VerdictsView verdicts() {
    Map<Boolean, Integer> counts = queries.verdictCounts();
    return new VerdictsView(
        counts.getOrDefault(true, 0), counts.getOrDefault(false, 0), queries.reasonCounts());
  }

  /** The owner wants a find that was set aside, so it is a new find again. */
  @Transactional
  public OfferView confirmCymbal(UUID offerId) {
    Instant now = clock.instant();
    if (queries.offer(offerId).isEmpty()) {
      throw noOffer();
    }
    screenings.confirm(offerId, now);
    return view(queries.offer(offerId).orElseThrow(ScoutInbox::noOffer), now);
  }

  @Transactional
  public void note(UUID offerId, long version, String note) {
    Review review = current(offerId, version);
    offers.update(review.write(note, clock.instant()));
  }

  /**
   * Keeps what the owner says about the quote of a cymbal, in place of what was read or estimated.
   * The owner's own data, so it stays when the provider's content is removed.
   */
  @Transactional
  public OfferView correct(UUID offerId, CorrectionCommand command) {
    OfferRow row = queries.offer(offerId).orElseThrow(ScoutInbox::noOffer);
    if (!DeliveredCosts.cymbal(
        row.offer().category(),
        row.offer().listing() == null ? null : row.offer().listing().title())) {
      throw new RuleViolationException(
          "scout_quote_cymbals_only", "Only cymbals are quoted delivered in Mexico");
    }
    offers.correct(
        new QuoteCorrection(
            offerId,
            command.diameterInches(),
            command.grams(),
            QuoteCorrection.box(command.boxLength(), command.boxWidth(), command.boxHeight()),
            command.madeIn(),
            clock.instant()));
    return view(queries.offer(offerId).orElseThrow(ScoutInbox::noOffer), clock.instant());
  }

  /** What the find would cost delivered at the price that the owner thinks of offering. */
  @Transactional(readOnly = true)
  public QuoteView quoteAt(UUID offerId, BigDecimal price) {
    Proposal.checkAmount(price);
    OfferRow row = queries.offer(offerId).orElseThrow(ScoutInbox::noOffer);
    if (view(row, clock.instant()).quote() == null) {
      throw new RuleViolationException(
          "scout_not_quotable", "There is no delivered cost for this find. Check it again first");
    }
    return costs.quoteAt(row, price);
  }

  /** Takes note of an offer that the owner sent on the marketplace. Sends nothing. */
  @Transactional
  public OfferView propose(UUID offerId, long version, BigDecimal amount) {
    Instant now = clock.instant();
    Review review = current(offerId, version);
    Proposal sent =
        Proposal.sent(offers.find(offerId).orElseThrow(ScoutInbox::noOffer), amount, now);
    offers.keep(sent);
    return noted(review, DecisionAction.OFFER_SENT, sent, now);
  }

  /** What the seller answered, as the owner read it on the marketplace. */
  @Transactional
  public OfferView answer(UUID offerId, long version, boolean accepted) {
    Instant now = clock.instant();
    Review review = current(offerId, version);
    Proposal answered = sentOffer(offerId).answered(accepted, now);
    offers.keep(answered);
    return noted(
        review,
        accepted ? DecisionAction.OFFER_ACCEPTED : DecisionAction.OFFER_DECLINED,
        answered,
        now);
  }

  /** For an offer noted by mistake. One that was really sent is taken back on the marketplace. */
  @Transactional
  public OfferView withdraw(UUID offerId, long version) {
    Review review = current(offerId, version);
    Proposal sent = sentOffer(offerId);
    offers.removeProposal(offerId);
    return noted(review, DecisionAction.OFFER_WITHDRAWN, sent, clock.instant());
  }

  private Proposal sentOffer(UUID offerId) {
    return offers
        .proposal(offerId)
        .orElseThrow(() ->
            new NotFoundException("scout_offer_not_sent", "No offer was noted for this find"));
  }

  private OfferView noted(Review review, DecisionAction action, Proposal proposal, Instant now) {
    offers.update(review.propose(action, now));
    String amount = proposal.currency() + " " + proposal.amount().toPlainString();
    offers.add(Decision.of(review.offerId(), action, amount, now));
    return view(queries.offer(review.offerId()).orElseThrow(ScoutInbox::noOffer), now);
  }

  /** What a cymbal the owner describes costs delivered in Mexico. Nothing is stored. */
  public QuoteView quote(DescribedCymbal cymbal) {
    return costs.quote(
        new DeliveredCosts.Described(
            cymbal.price(),
            cymbal.currency(),
            cymbal.shipping(),
            Boolean.TRUE.equals(cymbal.auction()),
            cymbal.itemCountry(),
            cymbal.brand(),
            cymbal.model(),
            cymbal.type(),
            cymbal.diameterInches(),
            cymbal.grams(),
            QuoteCorrection.box(cymbal.boxLength(), cymbal.boxWidth(), cymbal.boxHeight()),
            cymbal.madeIn()));
  }

  /** Asks the provider at once. Fails with a clear message when it can't. */
  public void refresh(UUID offerId) {
    try {
      checks.check(offerId);
    } catch (ProviderException e) {
      throw new RuleViolationException(e.code(), e.getMessage());
    }
  }

  /**
   * Which cymbal a find is, as far as its listing says. Asks the provider for what the seller
   * filled in, and makes do with the title where that fails. Nothing of it is stored or sent on.
   */
  public CymbalReading read(UUID offerId) {
    ItemDetails details = ItemDetails.NONE;
    try {
      details = checks.check(offerId);
    } catch (ProviderException | RuleViolationException e) {
      log.info("Only the title of a find could be read: {}", e.getMessage());
    }
    OfferRow row = queries.offer(offerId).orElseThrow(ScoutInbox::noOffer);
    OfferView offer = view(row, clock.instant());
    if (offer.hidden() || row.offer().listing() == null) {
      throw new RuleViolationException(
          "scout_not_readable", "The listing can't be shown any more, so there is nothing to read");
    }
    QuoteView quote = offer.quote();
    return CymbalReading.of(
        row.offer().listing().title(),
        details,
        row.offer().listing().condition(),
        quote == null
            ? CymbalTitle.read(row.offer().listing().title())
            : new CymbalTitle(quote.diameterInches(), quote.type(), !quote.pair()));
  }

  private Review current(UUID offerId, long version) {
    Review review = offers.review(offerId).orElseThrow(ScoutInbox::noOffer);
    if (review.version() != version) {
      throw new ConflictException(
          "scout_changed", "This was changed in the meantime. Reload the page");
    }
    return review;
  }

  private OfferView view(OfferRow row, Instant now) {
    return view(row, now, new DeliveredCosts.Memo());
  }

  private OfferView view(OfferRow row, Instant now, DeliveredCosts.Memo memo) {
    DiscoveryProvider provider = providers.find(row.offer().provider()).orElse(null);
    ProviderDescription description = provider == null ? null : provider.describe();
    boolean canRefresh =
        provider != null
            && provider.connection().ready()
            && description.capabilities().contains(Capability.ITEM_DETAILS)
            && row.offer().listing() != null;
    return Mapping.offer(row, description, canRefresh, now, each -> costs.quote(each, memo));
  }

  private static NotFoundException noOffer() {
    return new NotFoundException("scout_offer_unknown", "Unknown offer");
  }
}
