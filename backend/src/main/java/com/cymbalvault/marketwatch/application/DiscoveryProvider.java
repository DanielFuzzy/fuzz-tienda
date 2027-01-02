package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.ItemDetails;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A place that can be searched for equipment the owner might buy: a marketplace or a shop with an
 * authorized interface. Each one says what it can do, and does only that. Nothing here buys, bids,
 * offers or signs in as the owner.
 *
 * <p>What a provider returns is text of strangers. It is stored and shown, never followed, and goes
 * to an AI only where {@link DataPolicy#allowsAi()} says so.
 */
public interface DiscoveryProvider {

  ProviderDescription describe();

  /** Whether its keys are set, without calling anybody. Never contains a key. */
  ConnectionState connection();

  /** Calls the provider with as little as possible, to see whether the keys work. */
  ConnectionTest test();

  /**
   * Checks and tidies the settings that only this provider understands.
   *
   * @throws com.cymbalvault.shared.domain.RuleViolationException when one is not valid
   */
  Map<String, String> checkSettings(String marketplace, Map<String, String> settings);

  /** How well each criterion can be used on this marketplace with these settings. */
  List<CriterionSupport> translate(
      SearchCriteria criteria, String marketplace, Map<String, String> settings);

  /**
   * One page of results.
   *
   * @param cursor null for the first page, else {@link SearchPage#nextCursor()} of the one before
   * @throws ProviderException when the provider refuses or can't be reached
   */
  SearchPage search(
      SearchCriteria criteria, String marketplace, Map<String, String> settings, String cursor);

  /**
   * Asks again about one item, where {@link Capability#ITEM_DETAILS} allows it.
   *
   * @param deliverTo where the shipping cost is asked for, or null for none in particular
   * @throws ProviderException when the provider refuses or can't be reached
   */
  Lookup lookup(String marketplace, String externalId, Destination deliverTo);

  enum Capability {
    SEARCH,
    PAGINATION,
    /** Can be asked about one item again, which also tells whether it is still for sale. */
    ITEM_DETAILS,
    /** Says how many calls are left. */
    QUOTA_REPORTING
  }

  enum Criterion {
    CATEGORY,
    KEYWORDS,
    BRAND,
    MODEL,
    SIZE,
    CONDITION,
    PRICE,
    ITEM_LOCATION,
    SHIPS_TO,
    POSTAL_CODE,
    BUYING_FORMAT
  }

  enum Support {
    SUPPORTED,
    /** Used in a weaker form, such as words instead of a filter. Results are checked again here. */
    APPROXIMATED,
    UNSUPPORTED
  }

  /**
   * @param note in English, for the owner, such as "searched as words"
   */
  record CriterionSupport(Criterion criterion, Support support, String note) {}

  record Marketplace(String id, String name, String currency, String country) {}

  /** A setting only this provider understands, which the owner may give each subscription. */
  record SettingField(String key, String label, String hint) {}

  /**
   * What the provider's terms allow with its data, as far as we read them.
   *
   * @param freshness how old what is shown may be; older content is hidden until it is checked
   *     again
   * @param keepsHistory whether price and availability may be kept over time
   * @param retention how long content may stay after the offer was last seen
   * @param allowsAi whether content may go to an AI model
   * @param allowsPricing whether content may be used to suggest or model prices
   * @param attribution how results have to be credited
   */
  record DataPolicy(
      Duration freshness,
      boolean keepsHistory,
      Duration retention,
      boolean allowsAi,
      boolean allowsPricing,
      String attribution,
      String notes) {}

  /**
   * @param dailyCalls at most this many calls a day, counted here; null when there is no limit
   * @param pagesPerRun at most this many pages in one run
   * @param concurrentRuns at most this many runs at the same time in this instance
   * @param newestFirst whether results come newest first, so that a run may stop at a page with
   *     nothing new
   */
  record Limits(Integer dailyCalls, int pagesPerRun, int concurrentRuns, boolean newestFirst) {}

  /**
   * @param environment such as "sandbox" or "production", or null where there is only one
   */
  record ProviderDescription(
      String key,
      String name,
      String environment,
      List<Marketplace> marketplaces,
      Set<Capability> capabilities,
      List<SettingField> settings,
      DataPolicy policy,
      Limits limits) {

    public boolean offers(String marketplace) {
      return marketplaces.stream().anyMatch(known -> known.id().equals(marketplace));
    }
  }

  enum Status {
    READY,
    NOT_CONFIGURED
  }

  /**
   * @param missing names of settings of the server that are not set, never their values
   */
  record ConnectionState(Status status, List<String> missing) {

    public boolean ready() {
      return status == Status.READY;
    }
  }

  /** The message is our own, never text of the provider. */
  record ConnectionTest(boolean ok, String message) {}

  /**
   * @param calls how many calls it took
   * @param quotaRemaining what the provider says is left, or null
   */
  record SearchPage(List<Listing> items, String nextCursor, int calls, Integer quotaRemaining) {}

  /**
   * The item as it is now, or null when it is gone.
   *
   * @param details what the seller says beyond that, which is not stored
   */
  record Lookup(Listing listing, ItemDetails details, int calls) {

    public Lookup(Listing listing, int calls) {
      this(listing, ItemDetails.NONE, calls);
    }
  }
}
