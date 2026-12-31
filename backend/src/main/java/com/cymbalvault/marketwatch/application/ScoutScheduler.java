package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.Capability;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.DataPolicy;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.ProviderDescription;
import com.cymbalvault.marketwatch.domain.ExecutionRepository;
import com.cymbalvault.marketwatch.domain.ExecutionTrigger;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.marketwatch.domain.SearchDefinition;
import com.cymbalvault.marketwatch.domain.SearchExecution;
import com.cymbalvault.marketwatch.domain.SearchRepository;
import com.cymbalvault.marketwatch.domain.SearchSubscription;
import com.cymbalvault.shared.application.Outbox;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands due searches to the outbox, a few at a time. The schedule lives in the database: after a
 * restart whatever was due is still due, and two instances never take the same subscription.
 */
@Service
public class ScoutScheduler {

  /** Subscriptions taken at a time. The rest wait for the next round. */
  static final int BATCH = 20;

  /** Saved offers checked again at a time, for each provider. */
  static final int WATCHED = 10;

  private final SearchRepository searches;
  private final ExecutionRepository executions;
  private final OfferRepository offers;
  private final ProviderRegistry providers;
  private final Usage usage;
  private final Outbox outbox;
  private final Clock clock;

  ScoutScheduler(
      SearchRepository searches,
      ExecutionRepository executions,
      OfferRepository offers,
      ProviderRegistry providers,
      Usage usage,
      Outbox outbox,
      Clock clock) {
    this.searches = searches;
    this.executions = executions;
    this.offers = offers;
    this.providers = providers;
    this.usage = usage;
    this.outbox = outbox;
    this.clock = clock;
  }

  /**
   * @return how many runs were handed over
   */
  @Transactional
  public int queueDue() {
    Instant now = clock.instant();
    int queued = 0;
    for (SearchSubscription subscription : searches.lockDue(now, BATCH)) {
      boolean ready =
          providers.find(subscription.provider()).map(p -> p.connection().ready()).orElse(false);
      SearchDefinition definition = searches.definition(subscription.definitionId()).orElseThrow();
      if (!ready || definition.archived()) {
        searches.update(subscription.notConfigured(now));
        continue;
      }
      SearchExecution execution =
          SearchExecution.queue(subscription, ExecutionTrigger.SCHEDULED, now);
      // A run that is still open covers this time too.
      if (executions.add(execution)) {
        outbox.add(RunSearchJob.TOPIC, execution.id());
        queued++;
      }
      searches.update(subscription.queued(now));
    }
    return queued;
  }

  /**
   * Saved and contacted offers are checked again before their provider wants them hidden, as far as
   * the calls of the day allow.
   *
   * @return how many checks were handed over
   */
  @Transactional
  public int queueChecks() {
    Instant now = clock.instant();
    int queued = 0;
    for (DiscoveryProvider provider : providers.all()) {
      ProviderDescription description = provider.describe();
      if (!provider.connection().ready()
          || !description.capabilities().contains(Capability.ITEM_DETAILS)) {
        continue;
      }
      DataPolicy policy = description.policy();
      Instant before = now.minus(policy.freshness().multipliedBy(3).dividedBy(4));
      List<UUID> due = offers.watched(description.key(), before, WATCHED);
      if (due.isEmpty() || !usage.allows(description.key(), description.limits(), due.size())) {
        continue;
      }
      for (UUID offerId : due) {
        outbox.add(RefreshJob.TOPIC, offerId);
        queued++;
      }
    }
    return queued;
  }

  /**
   * Removes provider content that may not be kept any longer. The owner's decisions stay.
   *
   * @return how many offers were emptied
   */
  @Transactional
  public int forget() {
    Instant now = clock.instant();
    int emptied = 0;
    for (DiscoveryProvider provider : providers.all()) {
      ProviderDescription description = provider.describe();
      emptied += offers.forget(description.key(), now.minus(description.policy().retention()), now);
    }
    return emptied;
  }
}
