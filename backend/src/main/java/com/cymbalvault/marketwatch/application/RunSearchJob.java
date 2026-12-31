package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.Limits;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.SearchPage;
import com.cymbalvault.marketwatch.domain.ExecutionRepository;
import com.cymbalvault.marketwatch.domain.ExecutionStatus;
import com.cymbalvault.marketwatch.domain.ExecutionTrigger;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.marketwatch.domain.SearchDefinition;
import com.cymbalvault.marketwatch.domain.SearchExecution;
import com.cymbalvault.marketwatch.domain.SearchExecution.Counts;
import com.cymbalvault.marketwatch.domain.SearchRepository;
import com.cymbalvault.marketwatch.domain.SearchSubscription;
import com.cymbalvault.shared.application.OutboxHandler;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs one search, page by page. Each page is stored in its own transaction, so a run that dies
 * keeps what it stored, and the next attempt stores the same offers again without doubling them.
 * Calls to the provider happen outside any transaction.
 */
@Component
class RunSearchJob implements OutboxHandler {

  static final String TOPIC = "marketwatch.search";

  private static final Logger log = LoggerFactory.getLogger(RunSearchJob.class);

  /** Longer than a run of a few pages. Afterwards the attempt is left for later. */
  private static final long WAIT_MINUTES = 5;

  private final ExecutionRepository executions;
  private final SearchRepository searches;
  private final OfferRepository offers;
  private final OfferStore store;
  private final ProviderRegistry providers;
  private final Usage usage;
  private final TransactionTemplate transaction;
  private final Clock clock;
  private final Map<String, Semaphore> running = new ConcurrentHashMap<>();

  RunSearchJob(
      ExecutionRepository executions,
      SearchRepository searches,
      OfferRepository offers,
      OfferStore store,
      ProviderRegistry providers,
      Usage usage,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.executions = executions;
    this.searches = searches;
    this.offers = offers;
    this.store = store;
    this.providers = providers;
    this.usage = usage;
    this.transaction = new TransactionTemplate(transactions);
    this.clock = clock;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  /** It mostly waits for the provider. */
  @Override
  public Queue queue() {
    return Queue.WAITING;
  }

  private record Start(
      SearchExecution execution,
      SearchSubscription subscription,
      SearchDefinition definition,
      DiscoveryProvider provider) {}

  /** A failure that passes. The outbox tries again later, with growing pauses. */
  static final class TryAgainLater extends RuntimeException {
    TryAgainLater(String message, Throwable cause) {
      super(message, cause);
    }
  }

  @Override
  public void handle(UUID executionId) {
    Start start = transaction.execute(_ -> begin(executionId));
    if (start == null) {
      return;
    }
    Limits limits = start.provider().describe().limits();
    Semaphore gate =
        running.computeIfAbsent(
            start.subscription().provider(),
            _ -> new Semaphore(Math.max(1, limits.concurrentRuns())));
    boolean entered;
    try {
      entered = gate.tryAcquire(WAIT_MINUTES, TimeUnit.MINUTES);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new TryAgainLater("Interrupted while waiting for the provider", e);
    }
    if (!entered) {
      transaction.executeWithoutResult(
          _ -> retrying(executionId, "scout_busy", "Other searches of this source were running"));
      throw new TryAgainLater("Other searches of the same source are running", null);
    }
    try {
      run(start, limits);
    } finally {
      gate.release();
    }
  }

  @Override
  public void giveUp(UUID executionId) {
    transaction.executeWithoutResult(_ -> {
      SearchExecution execution = executions.lock(executionId).orElse(null);
      if (execution == null || !execution.status().open()) {
        return;
      }
      String code = execution.errorCode() == null ? "scout_gave_up" : execution.errorCode();
      end(
          execution,
          ExecutionStatus.FAILED,
          code,
          "Failed several times. It runs again at its next time");
    });
  }

  private Start begin(UUID executionId) {
    Instant now = clock.instant();
    SearchExecution execution = executions.lock(executionId).orElse(null);
    if (execution == null || !execution.status().open()) {
      return null;
    }
    SearchSubscription subscription =
        searches.subscription(execution.subscriptionId()).orElseThrow();
    SearchDefinition definition = searches.definition(subscription.definitionId()).orElseThrow();
    DiscoveryProvider provider = providers.find(execution.provider()).orElse(null);
    if (provider == null || !provider.connection().ready()) {
      skip(
          execution,
          subscription,
          "scout_provider_not_configured",
          "The source is not set up",
          now);
      return null;
    }
    boolean wanted =
        !definition.archived()
            && (subscription.active()
                || execution.trigger() == ExecutionTrigger.MANUAL
                    && subscription.state()
                        != com.cymbalvault.marketwatch.domain.SubscriptionState.ARCHIVED);
    if (!wanted) {
      skip(execution, subscription, "scout_subscription_paused", "The search was paused", now);
      return null;
    }
    SearchExecution started =
        execution.start(
            Mapping.notes(
                provider.translate(
                    definition.criteria(), subscription.marketplace(), subscription.settings())),
            now);
    executions.update(started);
    return new Start(started, subscription, definition, provider);
  }

  private void run(Start start, Limits limits) {
    UUID id = start.execution().id();
    String key = start.subscription().provider();
    boolean history = start.provider().describe().policy().keepsHistory();
    Set<String> seen = new HashSet<>();
    String cursor = null;
    ExecutionStatus end = ExecutionStatus.SUCCEEDED;
    String code = null;
    String detail = null;
    try {
      for (int page = 0; page < Math.max(1, limits.pagesPerRun()); page++) {
        if (!usage.allows(key, limits, 1)) {
          end = page == 0 ? ExecutionStatus.FAILED : ExecutionStatus.PARTIAL;
          code = "scout_quota_reached";
          detail = "The calls for today are used up";
          break;
        }
        if (page > 0 && !stillWanted(start)) {
          end = ExecutionStatus.CANCELLED;
          code = "scout_subscription_paused";
          detail = "The search was paused while it ran";
          break;
        }
        SearchPage result =
            start
                .provider()
                .search(
                    start.definition().criteria(),
                    start.subscription().marketplace(),
                    start.subscription().settings(),
                    cursor);
        Counts counts =
            transaction.execute(_ -> {
              Instant now = clock.instant();
              usage.count(key, result.calls());
              Counts stored =
                  store.store(
                      start.subscription(),
                      start.definition().criteria(),
                      result.items(),
                      seen,
                      id,
                      history,
                      now);
              Counts withCalls =
                  new Counts(
                      stored.pages(),
                      stored.found(),
                      stored.newOffers(),
                      stored.updatedOffers(),
                      stored.duplicates(),
                      stored.rejected(),
                      result.calls());
              SearchExecution current = executions.lock(id).orElseThrow();
              executions.update(current.progress(withCalls, result.quotaRemaining()));
              return stored;
            });
        cursor = result.nextCursor();
        if (cursor == null || limits.newestFirst() && counts.newOffers() == 0) {
          break;
        }
      }
    } catch (ProviderException e) {
      usage.count(key, e.calls());
      if (e.passes()) {
        transaction.executeWithoutResult(_ -> retrying(id, e.code(), e.getMessage()));
        throw new TryAgainLater(e.getMessage(), e);
      }
      end = ExecutionStatus.FAILED;
      code = e.code();
      detail = e.getMessage();
    } catch (RuntimeException e) {
      log.warn("A search of {} failed unexpectedly", key, e);
      transaction.executeWithoutResult(
          _ -> retrying(id, "scout_unexpected", "Something unexpected failed. It is tried again"));
      throw e;
    }
    ExecutionStatus status = end;
    String finalCode = code;
    String finalDetail = detail;
    transaction.executeWithoutResult(_ -> {
      SearchExecution current = executions.lock(id).orElseThrow();
      if (current.status().open()) {
        end(current, status, finalCode, finalDetail);
      }
    });
  }

  private boolean stillWanted(Start start) {
    return transaction.execute(_ -> {
      SearchSubscription now = searches.subscription(start.subscription().id()).orElseThrow();
      return now.active()
          || start.execution().trigger() == ExecutionTrigger.MANUAL
              && now.state() != com.cymbalvault.marketwatch.domain.SubscriptionState.ARCHIVED;
    });
  }

  private void retrying(UUID id, String code, String detail) {
    executions
        .lock(id)
        .filter(e -> e.status().open())
        .ifPresent(e -> executions.update(e.retrying(code, detail, null)));
  }

  private void skip(
      SearchExecution execution,
      SearchSubscription subscription,
      String code,
      String detail,
      Instant now) {
    executions.update(execution.skip(code, detail, now));
    SearchSubscription locked = searches.lockSubscription(subscription.id()).orElseThrow();
    searches.update(locked.finished(ExecutionStatus.SKIPPED, now));
  }

  private void end(SearchExecution execution, ExecutionStatus status, String code, String detail) {
    Instant now = clock.instant();
    int created = offers.firstSeenBy(execution.id());
    executions.update(execution.finish(status, created, code, detail, now));
    searches
        .lockSubscription(execution.subscriptionId())
        .ifPresent(s -> searches.update(s.finished(status, now)));
  }
}
