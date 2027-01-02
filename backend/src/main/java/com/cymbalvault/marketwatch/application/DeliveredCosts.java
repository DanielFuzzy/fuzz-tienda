package com.cymbalvault.marketwatch.application;

import com.cymbalvault.collection.api.CymbalWeights;
import com.cymbalvault.collection.api.CymbalWeights.Estimate;
import com.cymbalvault.currency.api.CurrentRates;
import com.cymbalvault.currency.api.CurrentRates.Converted;
import com.cymbalvault.marketwatch.application.ScoutQueries.OfferRow;
import com.cymbalvault.marketwatch.application.ScoutQueries.SearchWords;
import com.cymbalvault.marketwatch.application.ScoutViews.Amount;
import com.cymbalvault.marketwatch.application.ScoutViews.QuoteView;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.CymbalTitle;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.EstafetaRates;
import com.cymbalvault.marketwatch.domain.ImportQuote;
import com.cymbalvault.marketwatch.domain.ImportQuote.Box;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.QuoteCorrection;
import com.cymbalvault.marketwatch.domain.ReviewState;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * What a cymbal of Gear Scout costs delivered to the owner in Mexico, imported through Estafeta
 * Members (ADR 0066). It is worked out when a page asks, from what eBay says now, the owner's
 * corrections and estimates, so it is shown only together with eBay's content and is never stored
 * or used to suggest prices.
 */
@Component
class DeliveredCosts {

  private static final Logger LOG = LoggerFactory.getLogger(DeliveredCosts.class);
  private static final String USD = "USD";
  private static final String MXN = "MXN";

  /** Where a value of the quote came from. */
  enum From {
    /** The owner said so. */
    OWNER,
    /** Read from the title of the listing. */
    TITLE,
    /** Taken from the search that found it. */
    SEARCH,
    /** Estimated by the vault. */
    ESTIMATE,
    /** Worked out from the diameter. */
    DIAMETER,
    /** Nothing says it. */
    UNKNOWN
  }

  /** Remembers estimates for one page, since many finds are the same model and size. */
  static final class Memo {

    private final Map<CymbalWeights.Cymbal, Optional<Estimate>> weights = new HashMap<>();
  }

  private final CymbalWeights weights;
  private final CurrentRates rates;

  DeliveredCosts(CymbalWeights weights, CurrentRates rates) {
    this.weights = weights;
    this.rates = rates;
  }

  /** Null for anything but a cymbal with a price, and while the content is not shown. */
  QuoteView quote(OfferRow row, Memo memo) {
    Listing listing = row.offer().listing();
    if (listing == null
        || !cymbal(row.offer().category(), listing.title())
        || listing.price() == null
        || listing.currency() == null) {
      return null;
    }
    QuoteCorrection correction = row.correction();
    SearchWords search = row.search();
    CymbalTitle title = CymbalTitle.read(listing.title());
    CymbalTitle fromSearch =
        search == null
            ? CymbalTitle.NOTHING
            : CymbalTitle.read(search.size(), true)
                .or(CymbalTitle.read(words(search.model(), search.keywords())));
    CymbalTitle cymbal = title.or(fromSearch);

    BigDecimal diameter =
        correction != null && correction.diameterInches() != null
            ? correction.diameterInches()
            : cymbal.diameterInches();
    From diameterFrom =
        correction != null && correction.diameterInches() != null
            ? From.OWNER
            : title.diameterInches() != null
                ? From.TITLE
                : fromSearch.diameterInches() != null ? From.SEARCH : From.UNKNOWN;
    From typeFrom =
        title.type() != null ? From.TITLE : fromSearch.type() != null ? From.SEARCH : From.UNKNOWN;
    boolean pair = "HI_HAT".equals(cymbal.type()) && !cymbal.single();
    String inTitle = CymbalTitle.madeIn(listing.title());
    boolean toldMadeIn = correction != null && correction.madeIn() != null;
    String madeIn = toldMadeIn ? correction.madeIn() : inTitle;
    From madeInFrom = toldMadeIn ? From.OWNER : inTitle != null ? From.TITLE : From.UNKNOWN;
    boolean auction =
        listing.buyingFormats().contains(BuyingFormat.AUCTION)
            && !listing.buyingFormats().contains(BuyingFormat.FIXED_PRICE);
    boolean outsideUs = listing.itemCountry() != null && !"US".equals(listing.itemCountry());
    boolean shippingForLaredo = EstafetaRates.WAREHOUSE.is(listing.shippingTo());
    QuoteView.Builder view =
        new QuoteView.Builder()
            .cymbal(diameter, diameterFrom, cymbal.type(), typeFrom, pair)
            .madeIn(madeIn, madeInFrom)
            .flags(auction, outsideUs, listing.itemCountry(), shippingForLaredo)
            .listingShipsTo(listing.shippingTo())
            .correction(correction);

    Optional<Converted> price = usd(listing.price(), listing.currency());
    if (price.isEmpty()) {
      return view.status(QuoteView.Status.NO_RATE)
          .original(new Amount(listing.price(), listing.currency()), null)
          .build();
    }
    if (!USD.equals(listing.currency())) {
      view.original(new Amount(listing.price(), listing.currency()), price.get().rateDate());
    }
    BigDecimal shipping = null;
    if (shippingForLaredo && listing.shippingCost() != null && listing.shippingCurrency() != null) {
      Optional<Converted> cost = usd(listing.shippingCost(), listing.shippingCurrency());
      if (cost.isEmpty()) {
        return view.status(QuoteView.Status.NO_RATE)
            .original(new Amount(listing.price(), listing.currency()), null)
            .build();
      }
      shipping = cost.get().amount().amount();
      if (!USD.equals(listing.shippingCurrency())) {
        view.shippingOriginal(new Amount(listing.shippingCost(), listing.shippingCurrency()));
      }
    }
    if (diameter == null) {
      return view.status(QuoteView.Status.NEEDS_DIAMETER).build();
    }

    Integer grams = null;
    From gramsFrom = From.UNKNOWN;
    if (correction != null && correction.grams() != null) {
      grams = correction.grams();
      gramsFrom = From.OWNER;
    } else if (cymbal.type() != null) {
      Optional<Estimate> estimate =
          estimate(
              memo,
              new CymbalWeights.Cymbal(
                  search == null ? null : search.brand(),
                  null,
                  words(search == null ? null : search.model(), listing.title()),
                  cymbal.type(),
                  diameter,
                  null));
      if (estimate.isPresent()) {
        grams = estimate.get().likely() * (pair ? 2 : 1);
        gramsFrom = From.ESTIMATE;
      }
    }
    Box box =
        correction != null && correction.box() != null ? correction.box() : Box.forCymbal(diameter);
    From boxFrom = correction != null && correction.box() != null ? From.OWNER : From.DIAMETER;

    // Estafeta's table goes by where goods come from, so where the item is sent from
    // decides when nothing says where it was made.
    String taxedAs =
        madeIn == null
                && listing.itemCountry() != null
                && !EstafetaRates.NORTH_AMERICA.contains(listing.itemCountry())
            ? listing.itemCountry()
            : madeIn;
    ImportQuote quote =
        ImportQuote.of(price.get().amount().amount(), shipping, grams, box, taxedAs);
    Amount total = quote.total() == null ? null : new Amount(quote.total(), USD);
    Converted mxn =
        total == null ? null : rates.convert(new Money(quote.total(), USD), MXN).orElse(null);
    return view.status(
            switch (quote.outcome()) {
              case QUOTED -> QuoteView.Status.QUOTED;
              case ASK_ESTAFETA -> QuoteView.Status.ASK_ESTAFETA;
              case TOO_HEAVY -> QuoteView.Status.TOO_HEAVY;
              case TOO_LARGE -> QuoteView.Status.TOO_LARGE;
            })
        .weight(grams, gramsFrom)
        .box(box, boxFrom)
        .quote(quote)
        .inPesos(
            mxn == null ? null : new Amount(mxn.amount().amount(), MXN),
            mxn == null ? null : mxn.rateDate())
        .build();
  }

  /** What the find would cost at another price, such as one that the owner offers. */
  QuoteView quoteAt(OfferRow row, BigDecimal price) {
    DiscoveredOffer o = row.offer();
    DiscoveredOffer priced =
        new DiscoveredOffer(
            o.id(),
            o.provider(),
            o.marketplace(),
            o.externalId(),
            o.category(),
            o.listing().pricedAt(price),
            o.availability(),
            o.firstSeenAt(),
            o.lastSeenAt(),
            o.lastCheckedAt(),
            o.firstExecutionId(),
            o.contentRemovedAt());
    return quote(
        new OfferRow(
            priced,
            row.state(),
            row.note(),
            row.verdict(),
            row.reviewVersion(),
            row.search(),
            row.correction(),
            row.proposal(),
            row.setAside()),
        new Memo());
  }

  /**
   * A cymbal that is not a find, described by the owner, such as one seen on another site. Worked
   * out with the same rules, and never stored.
   */
  record Described(
      BigDecimal price,
      String currency,
      BigDecimal shipping,
      boolean auction,
      String itemCountry,
      String brand,
      String model,
      String type,
      BigDecimal diameterInches,
      Integer grams,
      Box box,
      String madeIn) {}

  QuoteView quote(Described cymbal) {
    if (cymbal.price() == null || cymbal.price().signum() < 0) {
      throw new RuleViolationException("scout_quote_price", "Enter the price of the cymbal");
    }
    String currency =
        cymbal.currency() == null || cymbal.currency().isBlank()
            ? USD
            : cymbal.currency().strip().toUpperCase(Locale.ROOT);
    Money.currency(currency);
    if (cymbal.shipping() != null && cymbal.shipping().signum() < 0) {
      throw new RuleViolationException("scout_quote_shipping", "Shipping can't be negative");
    }
    String kind = cymbal.type() == null ? "" : cymbal.type().strip().toUpperCase(Locale.ROOT);
    if (!kind.isEmpty() && !TYPE_WORDS.containsKey(kind)) {
      throw new RuleViolationException("scout_quote_type", "Choose a type of cymbal");
    }
    String country =
        cymbal.itemCountry() == null || cymbal.itemCountry().isBlank()
            ? "US"
            : cymbal.itemCountry().strip().toUpperCase(Locale.ROOT);
    if (!country.matches("[A-Z]{2}")) {
      throw new RuleViolationException(
          "scout_quote_item_country", "Where the item is needs a two-letter code");
    }
    String title =
        words(cymbal.brand(), cymbal.model(), kind.isEmpty() ? null : TYPE_WORDS.get(kind));
    Listing listing =
        new Listing(
                "described",
                null,
                title,
                null,
                null,
                null,
                cymbal.price(),
                currency,
                cymbal.shipping(),
                cymbal.shipping() == null ? null : currency,
                Set.of(cymbal.auction() ? BuyingFormat.AUCTION : BuyingFormat.FIXED_PRICE),
                country,
                null,
                null,
                Availability.AVAILABLE)
            .shippedTo(cymbal.shipping() == null ? null : EstafetaRates.WAREHOUSE);
    DiscoveredOffer offer =
        DiscoveredOffer.found(
            "owner", "owner", EquipmentCategory.CYMBALS, listing, null, Instant.EPOCH);
    QuoteCorrection correction =
        new QuoteCorrection(
            offer.id(),
            cymbal.diameterInches(),
            cymbal.grams(),
            cymbal.box(),
            cymbal.madeIn(),
            Instant.EPOCH);
    return quote(
        new OfferRow(
            offer,
            ReviewState.NEW,
            null,
            null,
            0,
            new SearchWords(cymbal.brand(), cymbal.model(), null, null),
            correction.empty() ? null : correction,
            null,
            null),
        new Memo());
  }

  /** Words of each type that {@link CymbalTitle} reads back. */
  private static final Map<String, String> TYPE_WORDS =
      Map.of(
          "CRASH", "crash",
          "RIDE", "ride",
          "HI_HAT", "hi-hats",
          "SPLASH", "splash",
          "CHINA", "china",
          "CRASH_RIDE", "crash ride",
          "EFFECTS", "stack",
          "BELL", "bell",
          "GONG", "gong");

  /**
   * A find of a cymbal search, or of a search for percussion or other equipment whose title says
   * that it is a cymbal, since cymbals are often searched for under those kinds too.
   */
  static boolean cymbal(EquipmentCategory category, String title) {
    if (category == EquipmentCategory.CYMBALS) {
      return true;
    }
    if (category != EquipmentCategory.PERCUSSION && category != EquipmentCategory.OTHER) {
      return false;
    }
    return title != null && CYMBAL_WORD.matcher(title).find();
  }

  private static final Pattern CYMBAL_WORD =
      Pattern.compile("\\b(cymbals?|platillos?|hi[- ]?hats?|hihats?)\\b", Pattern.CASE_INSENSITIVE);

  private Optional<Converted> usd(BigDecimal amount, String currency) {
    if (USD.equals(currency)) {
      return Optional.of(new Converted(new Money(amount, USD), LocalDate.now()));
    }
    try {
      return rates.convert(new Money(amount, currency), USD);
    } catch (RuntimeException e) {
      // An unknown currency of a stranger: no total rather than a wrong one.
      LOG.debug("No rate for {}", currency);
      return Optional.empty();
    }
  }

  private Optional<Estimate> estimate(Memo memo, CymbalWeights.Cymbal cymbal) {
    return memo.weights.computeIfAbsent(
        cymbal,
        key -> {
          try {
            return weights.estimate(key, CymbalWeights.Research.NOTHING);
          } catch (RuntimeException e) {
            LOG.warn("No weight estimate for a find: {}", e.getClass().getSimpleName());
            return Optional.empty();
          }
        });
  }

  private static String words(String... parts) {
    String joined =
        Stream.of(parts).filter(part -> part != null).collect(Collectors.joining(" ")).strip();
    return joined.isEmpty() ? null : joined;
  }
}
