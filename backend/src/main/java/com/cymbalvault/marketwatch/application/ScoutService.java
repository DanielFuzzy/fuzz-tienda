package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.CriterionSupport;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.ProviderDescription;
import com.cymbalvault.marketwatch.application.ScoutViews.DefinitionView;
import com.cymbalvault.marketwatch.application.ScoutViews.ExecutionView;
import com.cymbalvault.marketwatch.application.ScoutViews.OverviewView;
import com.cymbalvault.marketwatch.application.ScoutViews.ProviderView;
import com.cymbalvault.marketwatch.application.ScoutViews.SubscriptionView;
import com.cymbalvault.marketwatch.domain.ExecutionRepository;
import com.cymbalvault.marketwatch.domain.ExecutionStatus;
import com.cymbalvault.marketwatch.domain.ExecutionTrigger;
import com.cymbalvault.marketwatch.domain.Priority;
import com.cymbalvault.marketwatch.domain.Schedule;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.marketwatch.domain.SearchDefinition;
import com.cymbalvault.marketwatch.domain.SearchExecution;
import com.cymbalvault.marketwatch.domain.SearchRepository;
import com.cymbalvault.marketwatch.domain.SearchSubscription;
import com.cymbalvault.marketwatch.domain.SubscriptionState;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.PageResult;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The owner's searches, where they run and when, and running them by hand. */
@Service
public class ScoutService {

  /** More would only spend the calls of one provider faster. */
  static final int MOST_SUBSCRIPTIONS = 5;

  public record DefinitionCommand(
      String name, String notes, Priority priority, SearchCriteria criteria) {}

  public record SubscriptionCommand(
      String provider, String marketplace, Map<String, String> settings, Schedule schedule) {}

  private final SearchRepository searches;
  private final ExecutionRepository executions;
  private final ScoutQueries queries;
  private final ProviderRegistry providers;
  private final Usage usage;
  private final Screenings screenings;
  private final Outbox outbox;
  private final Clock clock;

  ScoutService(
      SearchRepository searches,
      ExecutionRepository executions,
      ScoutQueries queries,
      ProviderRegistry providers,
      Usage usage,
      Screenings screenings,
      Outbox outbox,
      Clock clock) {
    this.searches = searches;
    this.executions = executions;
    this.queries = queries;
    this.providers = providers;
    this.usage = usage;
    this.screenings = screenings;
    this.outbox = outbox;
    this.clock = clock;
  }

  // Searches

  @Transactional
  public UUID create(DefinitionCommand command, List<SubscriptionCommand> subscriptions) {
    Instant now = clock.instant();
    SearchDefinition definition =
        SearchDefinition.create(
            command.name(), command.notes(), command.priority(), command.criteria(), now);
    searches.add(definition);
    List<SubscriptionCommand> wanted = subscriptions == null ? List.of() : subscriptions;
    if (wanted.size() > MOST_SUBSCRIPTIONS) {
      throw tooMany();
    }
    for (SubscriptionCommand subscription : wanted) {
      subscribe(definition, subscription, SubscriptionState.ACTIVE, now);
    }
    return definition.id();
  }

  @Transactional
  public void edit(UUID id, long version, DefinitionCommand command) {
    SearchDefinition definition = current(id, version);
    searches.update(
        definition.edit(
            command.name(),
            command.notes(),
            command.priority(),
            command.criteria(),
            clock.instant()));
    screenings.screenAgain(id);
  }

  /** The copy and its sources start paused, so that nothing runs twice by surprise. */
  @Transactional
  public UUID copy(UUID id) {
    Instant now = clock.instant();
    SearchDefinition original = definitionOf(id);
    SearchDefinition copy = original.copy(now);
    searches.add(copy);
    for (SearchSubscription source : searches.subscriptionsOf(id)) {
      if (source.state() != SubscriptionState.ARCHIVED) {
        searches.add(
            SearchSubscription.create(
                copy.id(),
                source.provider(),
                source.marketplace(),
                source.settings(),
                source.schedule(),
                SubscriptionState.PAUSED,
                now));
      }
    }
    return copy.id();
  }

  @Transactional
  public void archive(UUID id, long version) {
    Instant now = clock.instant();
    searches.update(current(id, version).archive(now));
    for (SearchSubscription subscription : searches.subscriptionsOf(id)) {
      if (subscription.state() != SubscriptionState.ARCHIVED) {
        searches.update(subscription.archive(now));
      }
    }
  }

  @Transactional
  public void restore(UUID id, long version) {
    Instant now = clock.instant();
    searches.update(current(id, version).restore(now));
    for (SearchSubscription subscription : searches.subscriptionsOf(id)) {
      searches.update(subscription.restore(now));
    }
  }

  // Sources of a search

  @Transactional
  public UUID subscribe(UUID definitionId, SubscriptionCommand command) {
    SearchDefinition definition = definitionOf(definitionId);
    if (definition.archived()) {
      throw new ConflictException("scout_search_archived", "Restore the search first");
    }
    long open =
        searches.subscriptionsOf(definitionId).stream()
            .filter(s -> s.state() != SubscriptionState.ARCHIVED)
            .count();
    if (open >= MOST_SUBSCRIPTIONS) {
      throw tooMany();
    }
    return subscribe(definition, command, SubscriptionState.ACTIVE, clock.instant());
  }

  @Transactional
  public void change(
      UUID subscriptionId,
      long version,
      String marketplace,
      Map<String, String> settings,
      Schedule schedule) {
    SearchSubscription subscription = currentSubscription(subscriptionId, version);
    DiscoveryProvider provider = providers.get(subscription.provider());
    String market = checkedMarketplace(provider, marketplace);
    Map<String, String> checked =
        provider.checkSettings(market, settings == null ? Map.of() : settings);
    searches.update(subscription.change(market, checked, schedule, clock.instant()));
  }

  @Transactional
  public void pause(UUID subscriptionId, long version) {
    SearchSubscription subscription = currentSubscription(subscriptionId, version);
    searches.update(subscription.pause(clock.instant()));
  }

  @Transactional
  public void resume(UUID subscriptionId, long version) {
    SearchSubscription subscription = currentSubscription(subscriptionId, version);
    if (definitionOf(subscription.definitionId()).archived()) {
      throw new ConflictException("scout_search_archived", "Restore the search first");
    }
    searches.update(subscription.resume(clock.instant()));
  }

  @Transactional
  public void unsubscribe(UUID subscriptionId, long version) {
    SearchSubscription subscription = currentSubscription(subscriptionId, version);
    searches.update(subscription.archive(clock.instant()));
  }

  /** Runs at once, apart from the schedule. A run that is still open is not doubled. */
  @Transactional
  public UUID run(UUID subscriptionId) {
    Instant now = clock.instant();
    SearchSubscription subscription =
        searches.lockSubscription(subscriptionId).orElseThrow(ScoutService::noSubscription);
    if (subscription.state() == SubscriptionState.ARCHIVED
        || definitionOf(subscription.definitionId()).archived()) {
      throw new ConflictException("scout_subscription_archived", "This source was archived");
    }
    DiscoveryProvider provider = providers.ready(subscription.provider());
    if (!usage.allows(subscription.provider(), provider.describe().limits(), 1)) {
      throw new RuleViolationException(
          "scout_quota_reached", "The calls for today are used up. Try again tomorrow");
    }
    SearchExecution execution = SearchExecution.queue(subscription, ExecutionTrigger.MANUAL, now);
    if (!executions.add(execution)) {
      throw new ConflictException("scout_run_open", "This search is running already");
    }
    outbox.add(RunSearchJob.TOPIC, execution.id());
    return execution.id();
  }

  // Reading

  @Transactional(readOnly = true)
  public List<DefinitionView> definitions(boolean withArchived) {
    Map<UUID, Integer> fresh = queries.newOffersByDefinition();
    return searches.definitions(withArchived).stream().map(d -> view(d, fresh)).toList();
  }

  @Transactional(readOnly = true)
  public DefinitionView definition(UUID id) {
    return view(definitionOf(id), queries.newOffersByDefinition());
  }

  /** How each provider would use the criteria, before anything is saved. */
  @Transactional(readOnly = true)
  public Map<String, List<CriterionSupport>> translate(SearchCriteria criteria) {
    Map<String, List<CriterionSupport>> support = new LinkedHashMap<>();
    for (DiscoveryProvider provider : providers.all()) {
      ProviderDescription description = provider.describe();
      String market = description.marketplaces().getFirst().id();
      support.put(description.key(), provider.translate(criteria, market, Map.of()));
    }
    return support;
  }

  @Transactional(readOnly = true)
  public List<ProviderView> providers() {
    List<SearchSubscription> all = searches.subscriptions();
    return providers.all().stream().map(p -> providerView(p, all)).toList();
  }

  @Transactional(readOnly = true)
  public PageResult<ExecutionView> executions(
      UUID subscriptionId, UUID definitionId, int page, int size) {
    return queries.executions(subscriptionId, definitionId, page, size);
  }

  @Transactional(readOnly = true)
  public ExecutionView execution(UUID id) {
    return queries
        .execution(id)
        .orElseThrow(() -> new NotFoundException("scout_execution_unknown", "Unknown run " + id));
  }

  @Transactional(readOnly = true)
  public OverviewView overview() {
    List<SearchSubscription> all = searches.subscriptions();
    int active = (int) all.stream().filter(SearchSubscription::active).count();
    int paused = (int) all.stream().filter(s -> s.state() == SubscriptionState.PAUSED).count();
    int failing =
        (int)
            all.stream()
                .filter(s -> s.state() != SubscriptionState.ARCHIVED)
                .filter(s ->
                    ExecutionStatus.FAILED.name().equals(s.lastOutcome())
                        || SearchSubscription.NOT_CONFIGURED.equals(s.lastOutcome()))
                .count();
    Instant next =
        all.stream()
            .filter(SearchSubscription::active)
            .filter(
                s -> providers.find(s.provider()).map(p -> p.connection().ready()).orElse(false))
            .map(SearchSubscription::nextRunAt)
            .min(Comparator.naturalOrder())
            .orElse(null);
    return new OverviewView(
        active,
        paused,
        failing,
        searches.definitions(false).size(),
        queries.offerCounts(),
        next,
        providers.all().stream().map(p -> providerView(p, all)).toList(),
        queries.executions(null, null, 0, 8).items());
  }

  /** Calls the provider to see whether its keys work. */
  public DiscoveryProvider.ConnectionTest test(String providerKey) {
    DiscoveryProvider provider = providers.get(providerKey);
    if (!provider.connection().ready()) {
      return new DiscoveryProvider.ConnectionTest(
          false,
          "The keys are missing on the server: "
              + String.join(", ", provider.connection().missing()));
    }
    DiscoveryProvider.ConnectionTest result = provider.test();
    usage.count(providerKey, 1);
    return result;
  }

  // Helpers

  private UUID subscribe(
      SearchDefinition definition,
      SubscriptionCommand command,
      SubscriptionState state,
      Instant now) {
    DiscoveryProvider provider = providers.get(command.provider());
    String market = checkedMarketplace(provider, command.marketplace());
    boolean twice =
        searches.subscriptionsOf(definition.id()).stream()
            .anyMatch(s ->
                s.state() != SubscriptionState.ARCHIVED
                    && s.provider().equals(command.provider())
                    && s.marketplace().equals(market));
    if (twice) {
      throw new ConflictException(
          "scout_subscription_twice", "This search already runs on that marketplace");
    }
    Map<String, String> settings =
        provider.checkSettings(market, command.settings() == null ? Map.of() : command.settings());
    SearchSubscription subscription =
        SearchSubscription.create(
            definition.id(), command.provider(), market, settings, command.schedule(), state, now);
    searches.add(subscription);
    return subscription.id();
  }

  private static String checkedMarketplace(DiscoveryProvider provider, String marketplace) {
    ProviderDescription description = provider.describe();
    String market =
        marketplace == null || marketplace.isBlank()
            ? description.marketplaces().getFirst().id()
            : marketplace;
    if (!description.offers(market)) {
      throw new RuleViolationException(
          "scout_marketplace_unknown", description.name() + " has no marketplace " + market);
    }
    return market;
  }

  private DefinitionView view(SearchDefinition definition, Map<UUID, Integer> fresh) {
    List<SubscriptionView> subscriptions =
        searches.subscriptionsOf(definition.id()).stream()
            .filter(s -> definition.archived() || s.state() != SubscriptionState.ARCHIVED)
            .map(s -> subscriptionView(s, definition))
            .toList();
    return new DefinitionView(
        definition.id(),
        definition.name(),
        definition.notes(),
        definition.priority(),
        Mapping.criteria(definition.criteria()),
        definition.archived(),
        definition.createdAt(),
        definition.updatedAt(),
        definition.version(),
        subscriptions,
        fresh.getOrDefault(definition.id(), 0));
  }

  private SubscriptionView subscriptionView(SearchSubscription s, SearchDefinition definition) {
    DiscoveryProvider provider = providers.find(s.provider()).orElse(null);
    List<CriterionSupport> support =
        provider == null
            ? List.of()
            : provider.translate(definition.criteria(), s.marketplace(), s.settings());
    return new SubscriptionView(
        s.id(),
        s.definitionId(),
        s.provider(),
        provider == null ? s.provider() : provider.describe().name(),
        provider != null && provider.connection().ready(),
        s.marketplace(),
        s.settings(),
        Mapping.schedule(s.schedule()),
        s.state(),
        s.nextRunAt(),
        s.lastRunAt(),
        s.lastSuccessAt(),
        s.lastOutcome(),
        s.consecutiveFailures(),
        executions.openOf(s.id()).map(SearchExecution::id).orElse(null),
        support,
        s.version());
  }

  private ProviderView providerView(DiscoveryProvider provider, List<SearchSubscription> all) {
    ProviderDescription d = provider.describe();
    DiscoveryProvider.ConnectionState connection = provider.connection();
    int subscriptions =
        (int)
            all.stream()
                .filter(s -> s.provider().equals(d.key()))
                .filter(s -> s.state() != SubscriptionState.ARCHIVED)
                .count();
    return new ProviderView(
        d.key(),
        d.name(),
        d.environment(),
        connection.status().name(),
        connection.missing(),
        d.marketplaces(),
        d.capabilities(),
        d.settings(),
        Mapping.policy(d.policy()),
        d.limits().dailyCalls(),
        usage.today(d.key()),
        d.limits().pagesPerRun(),
        subscriptions,
        queries.lastExecution(d.key()).orElse(null));
  }

  private SearchDefinition definitionOf(UUID id) {
    return searches
        .definition(id)
        .orElseThrow(() -> new NotFoundException("scout_search_unknown", "Unknown search " + id));
  }

  private SearchDefinition current(UUID id, long version) {
    SearchDefinition definition = definitionOf(id);
    stale(definition.version(), version);
    return definition;
  }

  private SearchSubscription currentSubscription(UUID id, long version) {
    SearchSubscription subscription =
        searches.subscription(id).orElseThrow(ScoutService::noSubscription);
    stale(subscription.version(), version);
    return subscription;
  }

  private static void stale(long current, long expected) {
    if (!Objects.equals(current, expected)) {
      throw new ConflictException(
          "scout_changed", "This was changed in the meantime. Reload the page");
    }
  }

  private static NotFoundException noSubscription() {
    return new NotFoundException("scout_subscription_unknown", "Unknown source of a search");
  }

  private static RuleViolationException tooMany() {
    return new RuleViolationException(
        "scout_subscriptions_limit",
        "A search runs on at most " + MOST_SUBSCRIPTIONS + " marketplaces");
  }
}
