package com.cymbalvault;

import com.cymbalvault.marketwatch.application.DiscoveryProvider;
import com.cymbalvault.marketwatch.application.ProviderException;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.ItemDetails;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** A marketplace that answers what the tests prepare. Its keys are "set" unless a test says not. */
public class ScoutProviderStub implements DiscoveryProvider {

  @TestConfiguration(proxyBeanMethods = false)
  public static class Configuration {

    @Bean
    ScoutProviderStub scoutProvider() {
      return new ScoutProviderStub();
    }
  }

  public volatile boolean ready = true;
  public volatile boolean keepsHistory = true;
  public volatile Integer dailyCalls = 1000;

  /** One list for each page. */
  public final List<List<Listing>> pages = new CopyOnWriteArrayList<>();

  public volatile ProviderException failure;
  public volatile Listing lookup;
  public volatile ItemDetails details = ItemDetails.NONE;
  public volatile Destination deliveredTo;
  public final List<String> cursors = new CopyOnWriteArrayList<>();

  public void reset() {
    ready = true;
    keepsHistory = true;
    dailyCalls = 1000;
    pages.clear();
    failure = null;
    lookup = null;
    details = ItemDetails.NONE;
    deliveredTo = null;
    cursors.clear();
  }

  public static Listing listing(String id, String price) {
    return listing(id, price, "Zildjian K Custom Dark Crash 18 " + id);
  }

  public static Listing listing(String id, String price, String title) {
    return new Listing(
        id,
        "https://market.example/item/" + id,
        title,
        null,
        ItemCondition.USED,
        "Used",
        new BigDecimal(price),
        "USD",
        new BigDecimal("25.00"),
        "USD",
        Set.of(BuyingFormat.FIXED_PRICE),
        "US",
        null,
        null,
        Availability.AVAILABLE);
  }

  @Override
  public ProviderDescription describe() {
    return new ProviderDescription(
        "stub",
        "Stub market",
        "sandbox",
        List.of(new Marketplace("STUB_US", "Stub US", "USD", "US")),
        EnumSet.of(Capability.SEARCH, Capability.PAGINATION, Capability.ITEM_DETAILS),
        List.of(new SettingField("color", "Color", "red or blue")),
        new DataPolicy(
            Duration.ofHours(6),
            keepsHistory,
            Duration.ofDays(30),
            false,
            false,
            "Stub market",
            null),
        new Limits(dailyCalls, 3, 2, false));
  }

  @Override
  public ConnectionState connection() {
    return ready
        ? new ConnectionState(Status.READY, List.of())
        : new ConnectionState(Status.NOT_CONFIGURED, List.of("STUB_KEY"));
  }

  @Override
  public ConnectionTest test() {
    return new ConnectionTest(true, "Connected");
  }

  @Override
  public Map<String, String> checkSettings(String marketplace, Map<String, String> settings) {
    String color = settings.get("color");
    if (color != null && !color.equals("red") && !color.equals("blue")) {
      throw new RuleViolationException("stub_color", "Choose red or blue");
    }
    return color == null ? Map.of() : Map.of("color", color);
  }

  @Override
  public List<CriterionSupport> translate(
      SearchCriteria criteria, String marketplace, Map<String, String> settings) {
    List<CriterionSupport> support = new ArrayList<>();
    support.add(new CriterionSupport(Criterion.KEYWORDS, Support.SUPPORTED, null));
    support.add(new CriterionSupport(Criterion.SIZE, Support.APPROXIMATED, "searched as words"));
    support.add(new CriterionSupport(Criterion.SHIPS_TO, Support.UNSUPPORTED, null));
    return support;
  }

  @Override
  public SearchPage search(
      SearchCriteria criteria, String marketplace, Map<String, String> settings, String cursor) {
    cursors.add(String.valueOf(cursor));
    if (failure != null) {
      throw failure;
    }
    int page = cursor == null ? 0 : Integer.parseInt(cursor);
    Destination place = Destination.of(criteria.shipsToCountry(), criteria.shipsToPostalCode());
    List<Listing> items =
        (page < pages.size() ? pages.get(page) : List.<Listing>of())
            .stream()
                .map(item -> item.shippingTo() == null ? item.shippedTo(place) : item)
                .toList();
    String next = page + 1 < pages.size() ? String.valueOf(page + 1) : null;
    return new SearchPage(items, next, 1, null);
  }

  @Override
  public Lookup lookup(String marketplace, String externalId, Destination deliverTo) {
    deliveredTo = deliverTo;
    if (failure != null) {
      throw failure;
    }
    return new Lookup(lookup == null ? null : lookup.shippedTo(deliverTo), details, 1);
  }
}
