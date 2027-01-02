package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.CriterionSupport;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.DataPolicy;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.ProviderDescription;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.Support;
import com.cymbalvault.marketwatch.application.ScoutQueries.OfferRow;
import com.cymbalvault.marketwatch.application.ScoutViews.Amount;
import com.cymbalvault.marketwatch.application.ScoutViews.CriteriaView;
import com.cymbalvault.marketwatch.application.ScoutViews.OfferView;
import com.cymbalvault.marketwatch.application.ScoutViews.PolicyView;
import com.cymbalvault.marketwatch.application.ScoutViews.ProposalView;
import com.cymbalvault.marketwatch.application.ScoutViews.QuoteView;
import com.cymbalvault.marketwatch.application.ScoutViews.ScheduleView;
import com.cymbalvault.marketwatch.application.ScoutViews.SetAsideView;
import com.cymbalvault.marketwatch.application.ScoutViews.VerdictView;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.Proposal;
import com.cymbalvault.marketwatch.domain.Schedule;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.marketwatch.domain.Verdict;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Turns stored things into what the pages read. */
final class Mapping {

  /** For offers of a provider the application no longer knows. */
  static final Duration UNKNOWN_FRESHNESS = Duration.ofHours(24);

  private Mapping() {}

  static CriteriaView criteria(SearchCriteria c) {
    return new CriteriaView(
        c.category(),
        c.keywords(),
        c.brand(),
        c.model(),
        c.size(),
        c.minCondition(),
        c.minPrice(),
        c.maxPrice(),
        c.currency(),
        c.itemCountry(),
        c.shipsToCountry(),
        c.shipsToPostalCode(),
        c.buyingFormats(),
        c.leftOut().words());
  }

  static ScheduleView schedule(Schedule s) {
    return new ScheduleView(s.kind(), s.hours(), s.at(), s.zone().getId());
  }

  static PolicyView policy(DataPolicy p) {
    return new PolicyView(
        p.freshness().toMinutes(),
        p.keepsHistory(),
        p.retention().toDays(),
        p.allowsAi(),
        p.allowsPricing(),
        p.attribution(),
        p.notes());
  }

  /** Notes for a run: every criterion that is not fully used. */
  static List<String> notes(List<CriterionSupport> support) {
    return support.stream()
        .filter(s -> s.support() != Support.SUPPORTED)
        .map(s ->
            s.criterion().name()
                + ": "
                + s.support().name().toLowerCase(Locale.ROOT)
                + (s.note() == null ? "" : " (" + s.note() + ")"))
        .toList();
  }

  static Amount amount(BigDecimal value, String currency) {
    return value == null || currency == null ? null : new Amount(value, currency);
  }

  /**
   * Content older than the provider allows, or already removed, is left out. The identity, the
   * address and the owner's own decisions always stay.
   */
  static OfferView offer(
      OfferRow row,
      ProviderDescription provider,
      boolean canRefresh,
      Instant now,
      Function<OfferRow, QuoteView> quote) {
    DiscoveredOffer offer = row.offer();
    Duration freshness = provider == null ? UNKNOWN_FRESHNESS : provider.policy().freshness();
    Instant freshUntil = offer.lastCheckedAt().plus(freshness);
    Listing listing = offer.listing();
    boolean removed = listing == null;
    boolean hidden = removed || !now.isBefore(freshUntil);
    Listing shown = hidden ? null : listing;
    return new OfferView(
        offer.id(),
        offer.provider(),
        provider == null ? offer.provider() : provider.name(),
        provider == null ? offer.provider() : provider.policy().attribution(),
        offer.marketplace(),
        offer.externalId(),
        listing == null ? null : listing.url(),
        hidden,
        removed,
        shown == null ? null : shown.title(),
        shown == null ? null : shown.imageUrl(),
        offer.category(),
        shown == null ? null : shown.condition(),
        shown == null ? null : shown.conditionText(),
        shown == null ? null : amount(shown.price(), shown.currency()),
        shown == null ? null : amount(shown.shippingCost(), shown.shippingCurrency()),
        shown == null ? java.util.Set.of() : shown.buyingFormats(),
        shown == null ? null : shown.itemCountry(),
        shown == null ? null : shown.listedAt(),
        shown == null ? null : shown.endsAt(),
        offer.availability(),
        offer.firstSeenAt(),
        offer.lastSeenAt(),
        offer.lastCheckedAt(),
        freshUntil,
        canRefresh,
        row.state(),
        row.note(),
        verdict(row.verdict()),
        proposal(row.proposal()),
        row.reviewVersion(),
        // Only together with the content it is worked out from (ADR 0056).
        hidden ? null : quote.apply(row),
        row.setAside() == null
            ? null
            : new SetAsideView(row.setAside().reason(), row.setAside().word()));
  }

  private static ProposalView proposal(Proposal sent) {
    return sent == null
        ? null
        : new ProposalView(
            amount(sent.amount(), sent.currency()),
            sent.sentAt(),
            sent.answer(),
            sent.answeredAt());
  }

  private static VerdictView verdict(Verdict verdict) {
    return verdict == null
        ? null
        : new VerdictView(
            verdict.good(),
            verdict.reasons(),
            verdict.item(),
            amount(verdict.most(), verdict.currency()),
            verdict.judgedAt());
  }
}
