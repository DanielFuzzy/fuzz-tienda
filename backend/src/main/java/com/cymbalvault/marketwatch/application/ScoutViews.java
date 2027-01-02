package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.Capability;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.CriterionSupport;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.Marketplace;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.SettingField;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.DecisionAction;
import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.EstafetaRates;
import com.cymbalvault.marketwatch.domain.ExecutionStatus;
import com.cymbalvault.marketwatch.domain.ExecutionTrigger;
import com.cymbalvault.marketwatch.domain.ImportQuote;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.Priority;
import com.cymbalvault.marketwatch.domain.Proposal;
import com.cymbalvault.marketwatch.domain.QuoteCorrection;
import com.cymbalvault.marketwatch.domain.ReviewState;
import com.cymbalvault.marketwatch.domain.Schedule;
import com.cymbalvault.marketwatch.domain.Screening;
import com.cymbalvault.marketwatch.domain.SubscriptionState;
import com.cymbalvault.marketwatch.domain.VerdictReason;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What the pages of Gear Scout read. Never a key of a provider. */
public final class ScoutViews {

  private ScoutViews() {}

  public record Amount(BigDecimal amount, String currency) {}

  public record PolicyView(
      long freshnessMinutes,
      boolean keepsHistory,
      long retentionDays,
      boolean allowsAi,
      boolean allowsPricing,
      String attribution,
      String notes) {}

  public record ProviderView(
      String key,
      String name,
      String environment,
      String status,
      List<String> missingSettings,
      List<Marketplace> marketplaces,
      Set<Capability> capabilities,
      List<SettingField> settings,
      PolicyView policy,
      Integer dailyCalls,
      int callsToday,
      int pagesPerRun,
      int subscriptions,
      ExecutionView lastExecution) {}

  public record CriteriaView(
      EquipmentCategory category,
      String keywords,
      String brand,
      String model,
      String size,
      ItemCondition minCondition,
      BigDecimal minPrice,
      BigDecimal maxPrice,
      String currency,
      String itemCountry,
      String shipsToCountry,
      String shipsToPostalCode,
      Set<BuyingFormat> buyingFormats,
      List<String> leftOut) {}

  public record ScheduleView(Schedule.Kind kind, Integer hours, LocalTime at, String zone) {}

  public record SubscriptionView(
      UUID id,
      UUID definitionId,
      String provider,
      String providerName,
      boolean providerReady,
      String marketplace,
      Map<String, String> settings,
      ScheduleView schedule,
      SubscriptionState state,
      Instant nextRunAt,
      Instant lastRunAt,
      Instant lastSuccessAt,
      String lastOutcome,
      int consecutiveFailures,
      UUID openExecutionId,
      List<CriterionSupport> support,
      long version) {}

  public record DefinitionView(
      UUID id,
      String name,
      String notes,
      Priority priority,
      CriteriaView criteria,
      boolean archived,
      Instant createdAt,
      Instant updatedAt,
      long version,
      List<SubscriptionView> subscriptions,
      int newOffers) {}

  public record ExecutionView(
      UUID id,
      UUID subscriptionId,
      UUID definitionId,
      String definitionName,
      String provider,
      String marketplace,
      ExecutionTrigger trigger,
      ExecutionStatus status,
      Instant queuedAt,
      Instant startedAt,
      Instant finishedAt,
      int attempts,
      int pages,
      int found,
      int newOffers,
      int updatedOffers,
      int duplicates,
      int rejected,
      int calls,
      Integer quotaRemaining,
      String errorCode,
      String errorDetail,
      List<String> criteriaNotes) {}

  /** The offer that the owner says to have sent on the marketplace. */
  public record ProposalView(
      Amount amount, Instant sentAt, Proposal.Answer answer, Instant answeredAt) {}

  /**
   * An offer as the owner may see it now. When what the provider said is older than its terms
   * allow, {@code hidden} is true and its content is left out until it is checked again.
   */
  public record OfferView(
      UUID id,
      String provider,
      String providerName,
      String attribution,
      String marketplace,
      String externalId,
      String url,
      boolean hidden,
      boolean removed,
      String title,
      String imageUrl,
      EquipmentCategory category,
      ItemCondition condition,
      String conditionText,
      Amount price,
      Amount shipping,
      Set<BuyingFormat> buyingFormats,
      String itemCountry,
      Instant listedAt,
      Instant endsAt,
      Availability availability,
      Instant firstSeenAt,
      Instant lastSeenAt,
      Instant lastCheckedAt,
      Instant freshUntil,
      boolean canRefresh,
      ReviewState state,
      String note,
      VerdictView verdict,
      ProposalView proposal,
      long reviewVersion,
      QuoteView quote,
      SetAsideView setAside) {}

  /**
   * Why a find is set aside.
   *
   * @param word of our own list, such as "stand", or of the owner, or null
   */
  public record SetAsideView(Screening.Reason reason, String word) {}

  /** The rates of Estafeta Members that every quote uses, so that each step can be checked. */
  public record RatesView(
      String checked,
      String warehouse,
      BigDecimal salesTaxPercent,
      boolean salesTaxOnShipping,
      BigDecimal lowFeeUpTo,
      BigDecimal lowFee,
      BigDecimal fee,
      int kilosIncluded,
      BigDecimal perKilo,
      BigDecimal volumetricDivisor,
      List<String> northAmerica,
      BigDecimal taxFreeUpTo,
      BigDecimal lowerImportTaxUpTo,
      BigDecimal lowerImportTaxPercent,
      BigDecimal higherImportTaxPercent,
      BigDecimal otherImportTaxPercent,
      BigDecimal ivaPercent,
      BigDecimal mostValue,
      BigDecimal mostKilos,
      BigDecimal longestCm,
      BigDecimal mostGirthCm,
      BigDecimal boxMarginCm,
      BigDecimal boxHeightCm) {

    static final RatesView CURRENT =
        new RatesView(
            EstafetaRates.CHECKED.toString(),
            EstafetaRates.WAREHOUSE.country() + " " + EstafetaRates.WAREHOUSE.postalCode(),
            EstafetaRates.SALES_TAX.movePointRight(2),
            EstafetaRates.SALES_TAX_ON_SHIPPING,
            EstafetaRates.LOW_FEE_UP_TO,
            EstafetaRates.LOW_FEE,
            EstafetaRates.FEE,
            EstafetaRates.KILOS_INCLUDED,
            EstafetaRates.PER_KILO,
            EstafetaRates.VOLUMETRIC_DIVISOR,
            EstafetaRates.NORTH_AMERICA.stream().sorted(Comparator.reverseOrder()).toList(),
            EstafetaRates.TAX_FREE_UP_TO,
            EstafetaRates.LOWER_IMPORT_TAX_UP_TO,
            EstafetaRates.LOWER_IMPORT_TAX.movePointRight(2),
            EstafetaRates.HIGHER_IMPORT_TAX.movePointRight(2),
            EstafetaRates.OTHER_IMPORT_TAX.movePointRight(2),
            EstafetaRates.IVA.movePointRight(2),
            EstafetaRates.MOST_VALUE,
            EstafetaRates.MOST_KILOS,
            EstafetaRates.LONGEST_CM,
            EstafetaRates.MOST_GIRTH_CM,
            EstafetaRates.BOX_MARGIN_CM,
            EstafetaRates.BOX_HEIGHT_CM);
  }

  /** A box in centimetres. */
  public record BoxView(BigDecimal length, BigDecimal width, BigDecimal height) {}

  /** What the owner said about the quote of a find, as it was typed. */
  public record CorrectionView(
      BigDecimal diameterInches, Integer grams, BoxView box, String madeIn, Instant changedAt) {}

  /**
   * What a cymbal costs delivered to the owner in Mexico, imported with Estafeta (ADR 0066). Shown
   * only together with the provider's content. Amounts in US dollars.
   *
   * @param status whether there is a total, and if not, why
   * @param total null unless quoted
   * @param totalInPesos about the same in Mexican pesos, or null when no rate is known
   * @param shipping null when eBay's cost to Laredo is not known; the total is then without it
   * @param original the price as the listing gives it, when it is in another currency
   * @param diameterFrom OWNER, TITLE, SEARCH or UNKNOWN
   * @param gramsFrom OWNER, ESTIMATE or UNKNOWN; unknown means that the box decides
   * @param boxFrom OWNER or DIAMETER
   * @param madeIn the country of manufacture, or null when nothing says it
   * @param madeInFrom OWNER, TITLE or UNKNOWN
   * @param shippingFor where eBay was asked the shipping cost for, such as "MX" or "US 78041"
   * @param ratesChecked the month Estafeta's rates were last compared, such as 2026-12
   */
  public record QuoteView(
      Status status,
      Amount total,
      Amount totalInPesos,
      LocalDate pesoRateDate,
      Amount price,
      Amount shipping,
      Amount salesTax,
      Amount fee,
      Amount importTax,
      Amount iva,
      BigDecimal importTaxPercent,
      BigDecimal salesTaxPercent,
      boolean withoutShipping,
      Amount original,
      LocalDate originalRateDate,
      BigDecimal diameterInches,
      String diameterFrom,
      String type,
      String typeFrom,
      boolean pair,
      Integer grams,
      String gramsFrom,
      BoxView box,
      String boxFrom,
      BigDecimal volumetricKilos,
      BigDecimal chargeableKilos,
      String madeIn,
      String madeInFrom,
      boolean auction,
      boolean outsideUs,
      String itemCountry,
      boolean shippingForLaredo,
      String shippingFor,
      String ratesChecked,
      CorrectionView correction,
      Amount shippingOriginal,
      BigDecimal realKilos,
      BigDecimal salesTaxBase,
      BigDecimal feeBase,
      BigDecimal extraKilos,
      BigDecimal longestCm,
      BigDecimal girthCm,
      RatesView rates) {

    public enum Status {
      QUOTED,
      /** Without a diameter there is no box, so the owner is asked for it. */
      NEEDS_DIAMETER,
      /** The price is in a currency without a rate of the day. */
      NO_RATE,
      /** Worth more than Estafeta Members takes: a formal import. */
      ASK_ESTAFETA,
      TOO_HEAVY,
      TOO_LARGE
    }

    /** Puts a quote together step by step, since some stop early. */
    static final class Builder {

      private Status status;
      private Amount totalInPesos;
      private LocalDate pesoRateDate;
      private ImportQuote quote;
      private Amount original;
      private LocalDate originalRateDate;
      private BigDecimal diameter;
      private String diameterFrom;
      private String type;
      private String typeFrom;
      private boolean pair;
      private Integer grams;
      private String gramsFrom = "UNKNOWN";
      private BoxView box;
      private String boxFrom;
      private String madeIn;
      private String madeInFrom = "UNKNOWN";
      private boolean auction;
      private boolean outsideUs;
      private String itemCountry;
      private boolean forLaredo;
      private String shippingFor;
      private CorrectionView correction;
      private Amount shippingOriginal;

      Builder status(Status value) {
        status = value;
        return this;
      }

      Builder cymbal(
          BigDecimal diameterInches,
          Enum<?> diameterSource,
          String kind,
          Enum<?> kindSource,
          boolean pairOfHiHats) {
        diameter = diameterInches;
        diameterFrom = diameterSource.name();
        type = kind;
        typeFrom = kindSource.name();
        pair = pairOfHiHats;
        return this;
      }

      Builder madeIn(String country, Enum<?> source) {
        madeIn = country;
        madeInFrom = source.name();
        return this;
      }

      Builder flags(boolean isAuction, boolean abroad, String country, boolean laredo) {
        auction = isAuction;
        outsideUs = abroad;
        itemCountry = country;
        forLaredo = laredo;
        return this;
      }

      Builder listingShipsTo(Destination place) {
        shippingFor =
            place == null
                ? null
                : place.country() + (place.postalCode() == null ? "" : " " + place.postalCode());
        return this;
      }

      Builder correction(QuoteCorrection value) {
        correction =
            value == null
                ? null
                : new CorrectionView(
                    value.diameterInches(),
                    value.grams(),
                    box(value.box()),
                    value.madeIn(),
                    value.changedAt());
        return this;
      }

      Builder original(Amount amount, LocalDate rateDate) {
        original = amount;
        originalRateDate = rateDate;
        return this;
      }

      Builder shippingOriginal(Amount amount) {
        shippingOriginal = amount;
        return this;
      }

      Builder weight(Integer value, Enum<?> source) {
        grams = value;
        gramsFrom = source.name();
        return this;
      }

      Builder box(ImportQuote.Box value, Enum<?> source) {
        box = box(value);
        boxFrom = source.name();
        return this;
      }

      Builder quote(ImportQuote value) {
        quote = value;
        return this;
      }

      Builder inPesos(Amount amount, LocalDate rateDate) {
        totalInPesos = amount;
        pesoRateDate = rateDate;
        return this;
      }

      QuoteView build() {
        var q = quote;
        return new QuoteView(
            status,
            q == null || q.total() == null ? null : usd(q.total()),
            totalInPesos,
            pesoRateDate,
            q == null ? null : usd(q.price()),
            q == null || q.shipping() == null ? null : usd(q.shipping()),
            q == null ? null : usd(q.salesTax()),
            q == null ? null : usd(q.fee()),
            q == null ? null : usd(q.importTax()),
            q == null ? null : usd(q.iva()),
            q == null ? null : q.importRate().movePointRight(2).stripTrailingZeros().setScale(1),
            EstafetaRates.SALES_TAX.movePointRight(2),
            q != null && q.shipping() == null,
            original,
            originalRateDate,
            diameter,
            diameterFrom,
            type,
            typeFrom,
            pair,
            grams,
            gramsFrom,
            box,
            boxFrom,
            q == null ? null : q.volumetricKilos(),
            q == null ? null : q.chargeableKilos(),
            madeIn,
            madeInFrom,
            auction,
            outsideUs,
            itemCountry,
            forLaredo,
            shippingFor,
            EstafetaRates.CHECKED.toString(),
            correction,
            shippingOriginal,
            q == null ? null : q.realKilos(),
            q == null ? null : q.salesTaxBase(),
            q == null ? null : q.feeBase(),
            q == null ? null : q.extraKilos(),
            q == null ? null : q.longestCm(),
            q == null ? null : q.girthCm(),
            RatesView.CURRENT);
      }

      private static Amount usd(BigDecimal amount) {
        return amount == null ? null : new Amount(amount, "USD");
      }

      private static BoxView box(ImportQuote.Box value) {
        return value == null ? null : new BoxView(value.length(), value.width(), value.height());
      }
    }
  }

  /** What the owner decided about a deal. Nothing of it comes from the provider. */
  public record VerdictView(
      boolean good, Set<VerdictReason> reasons, String item, Amount most, Instant judgedAt) {}

  /** How much the owner has judged so far. */
  public record VerdictsView(int good, int notGood, Map<VerdictReason, Integer> reasons) {}

  public record SnapshotView(
      Instant observedAt, Amount price, Amount shipping, Availability availability) {}

  public record SightingView(
      UUID subscriptionId,
      UUID definitionId,
      String definitionName,
      String provider,
      String marketplace,
      Instant firstSeenAt,
      Instant lastSeenAt) {}

  public record DecisionView(DecisionAction action, String reason, Instant decidedAt) {}

  public record OfferDetail(
      OfferView offer,
      List<SnapshotView> snapshots,
      List<SightingView> sightings,
      List<DecisionView> decisions) {}

  public record OverviewView(
      int activeSubscriptions,
      int pausedSubscriptions,
      int failingSubscriptions,
      int searches,
      Map<ReviewState, Integer> offers,
      Instant nextRunAt,
      List<ProviderView> providers,
      List<ExecutionView> recentExecutions) {}
}
