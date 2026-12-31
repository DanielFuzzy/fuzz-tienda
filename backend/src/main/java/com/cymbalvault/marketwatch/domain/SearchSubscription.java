package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One search assigned to one provider and marketplace, with its own settings and schedule.
 *
 * @param settings what only this provider understands, already checked by it
 * @param lastOutcome the status of the last run, or NOT_CONFIGURED when the provider was off
 */
public record SearchSubscription(
    UUID id,
    UUID definitionId,
    String provider,
    String marketplace,
    Map<String, String> settings,
    Schedule schedule,
    SubscriptionState state,
    Instant nextRunAt,
    Instant lastRunAt,
    Instant lastSuccessAt,
    String lastOutcome,
    int consecutiveFailures,
    Instant createdAt,
    Instant updatedAt,
    long version) {

  public static final String NOT_CONFIGURED = "NOT_CONFIGURED";

  public SearchSubscription {
    if (provider == null || provider.isBlank()) {
      throw new RuleViolationException("scout_provider_required", "Choose a source");
    }
    if (marketplace == null || marketplace.isBlank()) {
      throw new RuleViolationException("scout_marketplace_required", "Choose a marketplace");
    }
    if (schedule == null) {
      throw new RuleViolationException("scout_schedule_required", "Choose how often to search");
    }
    settings = settings == null ? Map.of() : Map.copyOf(settings);
  }

  /** The first run is due at once. */
  public static SearchSubscription create(
      UUID definitionId,
      String provider,
      String marketplace,
      Map<String, String> settings,
      Schedule schedule,
      SubscriptionState state,
      Instant now) {
    return new SearchSubscription(
        UUID.randomUUID(),
        definitionId,
        provider,
        marketplace,
        settings,
        schedule,
        state,
        now,
        null,
        null,
        null,
        0,
        now,
        now,
        0);
  }

  public boolean active() {
    return state == SubscriptionState.ACTIVE;
  }

  public SearchSubscription change(
      String newMarketplace, Map<String, String> newSettings, Schedule newSchedule, Instant now) {
    notArchived();
    return new SearchSubscription(
        id,
        definitionId,
        provider,
        newMarketplace,
        newSettings,
        newSchedule,
        state,
        newSchedule.equals(schedule) ? nextRunAt : newSchedule.next(now),
        lastRunAt,
        lastSuccessAt,
        lastOutcome,
        consecutiveFailures,
        createdAt,
        now,
        version);
  }

  public SearchSubscription pause(Instant now) {
    notArchived();
    return withState(SubscriptionState.PAUSED, nextRunAt, now);
  }

  /** A run that was missed while paused is due at once. */
  public SearchSubscription resume(Instant now) {
    notArchived();
    return withState(SubscriptionState.ACTIVE, nextRunAt.isBefore(now) ? now : nextRunAt, now);
  }

  public SearchSubscription archive(Instant now) {
    return withState(SubscriptionState.ARCHIVED, nextRunAt, now);
  }

  /** The owner restores the search, but each of its sources starts paused. */
  public SearchSubscription restore(Instant now) {
    return state == SubscriptionState.ARCHIVED
        ? withState(SubscriptionState.PAUSED, nextRunAt, now)
        : this;
  }

  /** A scheduled run was handed over. The next one counts from now. */
  public SearchSubscription queued(Instant now) {
    return withNext(schedule.next(now), lastOutcome, now);
  }

  /** It was due, but its provider is off, so the run is left out. */
  public SearchSubscription notConfigured(Instant now) {
    return withNext(schedule.next(now), NOT_CONFIGURED, now);
  }

  public SearchSubscription finished(ExecutionStatus status, Instant now) {
    boolean success = status == ExecutionStatus.SUCCEEDED || status == ExecutionStatus.PARTIAL;
    boolean failure = status == ExecutionStatus.FAILED;
    return new SearchSubscription(
        id,
        definitionId,
        provider,
        marketplace,
        settings,
        schedule,
        state,
        nextRunAt,
        now,
        success ? now : lastSuccessAt,
        status.name(),
        failure ? consecutiveFailures + 1 : success ? 0 : consecutiveFailures,
        createdAt,
        now,
        version);
  }

  private void notArchived() {
    if (state == SubscriptionState.ARCHIVED) {
      throw new ConflictException("scout_subscription_archived", "This source was archived");
    }
  }

  private SearchSubscription withState(SubscriptionState next, Instant due, Instant now) {
    return new SearchSubscription(
        id,
        definitionId,
        provider,
        marketplace,
        settings,
        schedule,
        next,
        due,
        lastRunAt,
        lastSuccessAt,
        lastOutcome,
        consecutiveFailures,
        createdAt,
        now,
        version);
  }

  private SearchSubscription withNext(Instant due, String outcome, Instant now) {
    return new SearchSubscription(
        id,
        definitionId,
        provider,
        marketplace,
        settings,
        schedule,
        state,
        due,
        lastRunAt,
        lastSuccessAt,
        outcome,
        consecutiveFailures,
        createdAt,
        now,
        version);
  }
}
