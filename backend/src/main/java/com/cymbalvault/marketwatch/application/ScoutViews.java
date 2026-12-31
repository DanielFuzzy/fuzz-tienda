package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.Capability;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.CriterionSupport;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.Marketplace;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.SettingField;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.DecisionAction;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.ExecutionStatus;
import com.cymbalvault.marketwatch.domain.ExecutionTrigger;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.Priority;
import com.cymbalvault.marketwatch.domain.ReviewState;
import com.cymbalvault.marketwatch.domain.Schedule;
import com.cymbalvault.marketwatch.domain.SubscriptionState;
import com.cymbalvault.marketwatch.domain.VerdictReason;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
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
      Set<BuyingFormat> buyingFormats) {}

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
      long reviewVersion) {}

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
