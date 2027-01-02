package com.cymbalvault.marketwatch.infrastructure.ebay;

import com.cymbalvault.marketwatch.application.DiscoveryProvider;
import com.cymbalvault.marketwatch.application.ProviderException;
import com.cymbalvault.marketwatch.application.ProviderException.Kind;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.ItemDetails;
import com.cymbalvault.marketwatch.domain.ListedAs;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Finds listings with eBay's Browse API (item_summary/search and item), signed in as the
 * application, never as the owner. Production access to the Browse API is meant for eBay partners,
 * so until eBay approves the application only the sandbox works.
 *
 * <p>eBay's licence (as read on 2026-12-30, see ADR 0056) allows showing listings in the
 * application only, at most six hours old, and forbids using them to suggest prices for items on
 * eBay. So nothing of eBay is kept as a history, sent to an AI or used for prices here.
 */
@Component
class EbayBrowseProvider implements DiscoveryProvider {

  static final String KEY = "ebay";

  private static final String SCOPE = "https://api.ebay.com/oauth/api_scope";
  private static final Set<String> PAGES =
      Set.of("ebay.com", "ebay.ca", "ebay.co.uk", "ebay.de", "ebay.com.au");
  private static final Set<String> PICTURES = Set.of("ebayimg.com");
  private static final Pattern CATEGORY = Pattern.compile("\\d{1,10}");

  /** Cymbals, and Vintage Percussion > Cymbals, on eBay United States as of 2027-01-02. */
  private static final Set<String> CYMBAL_CATEGORIES = Set.of("41441", "181171");

  private static final Pattern CYMBAL_NAMES =
      Pattern.compile("(?:^|\\|)\\s*(?:vintage )?cymbals\\s*$", Pattern.CASE_INSENSITIVE);

  /** eBay can't page beyond this. */
  private static final int LAST_OFFSET = 9_999;

  /** Longer queries are cut by eBay. */
  private static final int LONGEST_QUERY = 100;

  static final List<Marketplace> MARKETPLACES =
      List.of(
          new Marketplace("EBAY_US", "eBay United States", "USD", "US"),
          new Marketplace("EBAY_CA", "eBay Canada", "CAD", "CA"),
          new Marketplace("EBAY_GB", "eBay United Kingdom", "GBP", "GB"),
          new Marketplace("EBAY_DE", "eBay Germany", "EUR", "DE"),
          new Marketplace("EBAY_AU", "eBay Australia", "AUD", "AU"));

  private static final String REGION = "region";

  /** The regions of the filter itemLocationRegion, which eBay doesn't take beside a country. */
  private static final Set<String> REGIONS =
      Set.of(
          "NORTH_AMERICA", "CONTINENTAL_EUROPE", "EUROPEAN_UNION", "UK_AND_IRELAND", "WORLDWIDE");

  private record Token(String value, Instant expiresAt) {}

  private final EbayProperties properties;
  private final JsonMapper json;
  private final Clock clock;
  private final HttpClient http =
      HttpClient.newBuilder()
          .connectTimeout(Duration.ofSeconds(10))
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();
  private Token token;

  EbayBrowseProvider(EbayProperties properties, JsonMapper json, Clock clock) {
    this.properties = properties;
    this.json = json;
    this.clock = clock;
  }

  @Override
  public ProviderDescription describe() {
    return new ProviderDescription(
        KEY,
        "eBay",
        properties.production() ? "production" : "sandbox",
        MARKETPLACES,
        EnumSet.of(Capability.SEARCH, Capability.PAGINATION, Capability.ITEM_DETAILS),
        List.of(
            new SettingField(
                "categoryId",
                "eBay category number",
                "Optional. The number of a category on eBay, such as the one in its address"),
            new SettingField(
                REGION,
                "eBay region of the item",
                "Optional. North America, Continental Europe, European Union, UK and Ireland or"
                    + " Worldwide. A country above goes first")),
        new DataPolicy(
            Duration.ofHours(6),
            false,
            Duration.ofDays(7),
            false,
            false,
            "eBay",
            "Listings stay eBay's. They are shown only here, at most six hours old, and never used"
                + " for prices or sent to an AI."),
        new Limits(
            Math.max(1, properties.dailyCalls()), Math.max(1, properties.pagesPerRun()), 2, true));
  }

  @Override
  public ConnectionState connection() {
    if (properties.configured()) {
      return new ConnectionState(Status.READY, List.of());
    }
    List<String> missing = new ArrayList<>();
    if (!EbayProperties.set(properties.clientId())) {
      missing.add("CYMBAL_EBAY_CLIENT_ID");
    }
    if (!EbayProperties.set(properties.clientSecret())) {
      missing.add("CYMBAL_EBAY_CLIENT_SECRET");
    }
    return new ConnectionState(Status.NOT_CONFIGURED, missing);
  }

  @Override
  public ConnectionTest test() {
    try {
      search(
          new SearchCriteria(
              com.cymbalvault.marketwatch.domain.EquipmentCategory.CYMBALS,
              "cymbal",
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null),
          "EBAY_US",
          Map.of(),
          null);
      return new ConnectionTest(true, "eBay answered a search");
    } catch (ProviderException e) {
      return new ConnectionTest(false, e.getMessage());
    }
  }

  @Override
  public Map<String, String> checkSettings(String marketplace, Map<String, String> settings) {
    Map<String, String> checked = new LinkedHashMap<>();
    String category = settings.get("categoryId");
    if (category != null && !category.isBlank()) {
      String trimmed = category.strip();
      if (!CATEGORY.matcher(trimmed).matches()) {
        throw new RuleViolationException(
            "scout_ebay_category", "The eBay category is a number of up to ten digits");
      }
      checked.put("categoryId", trimmed);
    }
    String region = settings.get(REGION);
    if (region != null && !region.isBlank()) {
      String code = region.strip().toUpperCase(Locale.ROOT).replaceAll("[ _-]+", "_");
      if (!REGIONS.contains(code)) {
        throw new RuleViolationException("scout_ebay_region", "eBay doesn't know this region");
      }
      checked.put(REGION, code);
    }
    for (String key : settings.keySet()) {
      if (!key.equals("categoryId") && !key.equals(REGION)) {
        throw new RuleViolationException("scout_setting_unknown", "eBay has no setting " + key);
      }
    }
    return checked;
  }

  @Override
  public List<CriterionSupport> translate(
      SearchCriteria criteria, String marketplace, Map<String, String> settings) {
    List<CriterionSupport> support = new ArrayList<>();
    if (settings.containsKey("categoryId")) {
      support.add(
          new CriterionSupport(
              Criterion.CATEGORY,
              Support.SUPPORTED,
              "eBay category " + settings.get("categoryId")));
    } else if (criteria.category().word() != null) {
      support.add(
          new CriterionSupport(
              Criterion.CATEGORY,
              Support.APPROXIMATED,
              "searched as the word \"" + criteria.category().word() + "\""));
    } else {
      support.add(new CriterionSupport(Criterion.CATEGORY, Support.UNSUPPORTED, null));
    }
    if (criteria.keywords() != null) {
      support.add(new CriterionSupport(Criterion.KEYWORDS, Support.SUPPORTED, null));
    }
    if (criteria.brand() != null) {
      support.add(new CriterionSupport(Criterion.BRAND, Support.APPROXIMATED, "searched as words"));
    }
    if (criteria.model() != null) {
      support.add(new CriterionSupport(Criterion.MODEL, Support.APPROXIMATED, "searched as words"));
    }
    if (criteria.size() != null) {
      support.add(new CriterionSupport(Criterion.SIZE, Support.APPROXIMATED, "searched as words"));
    }
    if (criteria.minCondition() != null) {
      support.add(
          EbayConditions.exact(criteria.minCondition())
              ? new CriterionSupport(Criterion.CONDITION, Support.SUPPORTED, null)
              : new CriterionSupport(
                  Criterion.CONDITION,
                  Support.APPROXIMATED,
                  "eBay often says only \"used\", without a grade"));
    }
    if (criteria.hasPrice()) {
      String currency = currencyOf(marketplace);
      support.add(
          criteria.currency().equals(currency)
              ? new CriterionSupport(Criterion.PRICE, Support.SUPPORTED, null)
              : new CriterionSupport(
                  Criterion.PRICE,
                  Support.APPROXIMATED,
                  "eBay converts from " + currency + " in its own way"));
    }
    if (criteria.itemCountry() != null || settings.containsKey(REGION)) {
      support.add(new CriterionSupport(Criterion.ITEM_LOCATION, Support.SUPPORTED, null));
    }
    if (criteria.shipsToCountry() != null) {
      support.add(new CriterionSupport(Criterion.SHIPS_TO, Support.SUPPORTED, null));
    }
    if (criteria.shipsToPostalCode() != null) {
      support.add(new CriterionSupport(Criterion.POSTAL_CODE, Support.SUPPORTED, null));
    }
    if (!criteria.buyingFormats().isEmpty()) {
      support.add(new CriterionSupport(Criterion.BUYING_FORMAT, Support.SUPPORTED, null));
    }
    return support;
  }

  @Override
  public SearchPage search(
      SearchCriteria criteria, String marketplace, Map<String, String> settings, String cursor) {
    int offset = cursor == null ? 0 : Integer.parseInt(cursor);
    int limit = Math.clamp(properties.pageSize(), 1, 200);
    Map<String, String> query = new LinkedHashMap<>();
    query.put("q", query(criteria, settings));
    if (settings.containsKey("categoryId")) {
      query.put("category_ids", settings.get("categoryId"));
    }
    String filter = filter(criteria, settings);
    if (!filter.isEmpty()) {
      query.put("filter", filter);
    }
    query.put("sort", "newlyListed");
    query.put("limit", String.valueOf(limit));
    query.put("offset", String.valueOf(offset));
    HttpRequest.Builder request =
        HttpRequest.newBuilder(
                URI.create(
                    properties.api() + "/buy/browse/v1/item_summary/search?" + encode(query)))
            .header("X-EBAY-C-MARKETPLACE-ID", marketplace);
    Destination place = Destination.of(criteria.shipsToCountry(), criteria.shipsToPostalCode());
    deliverTo(request, place);
    JsonNode body = call(request, 1);
    List<Listing> items = new ArrayList<>();
    for (JsonNode item : body.path("itemSummaries")) {
      listing(item)
          .map(found -> found.shippedTo(place).listedAs(listedAs(item, marketplace)))
          .ifPresent(items::add);
    }
    int nextOffset = offset + limit;
    boolean more = body.hasNonNull("next") && nextOffset <= LAST_OFFSET && !items.isEmpty();
    return new SearchPage(items, more ? String.valueOf(nextOffset) : null, 1, null);
  }

  @Override
  public Lookup lookup(String marketplace, String externalId, Destination deliverTo) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(
                URI.create(
                    properties.api()
                        + "/buy/browse/v1/item/"
                        + URLEncoder.encode(externalId, StandardCharsets.UTF_8)))
            .header("X-EBAY-C-MARKETPLACE-ID", marketplace);
    deliverTo(request, deliverTo);
    try {
      JsonNode item = call(request, 1);
      Optional<Listing> listing =
          listing(item)
              .map(found -> found.shippedTo(deliverTo).listedAs(listedAs(item, marketplace)));
      return new Lookup(listing.orElse(null), details(item), 1);
    } catch (ProviderException e) {
      if ("scout_ebay_gone".equals(e.code())) {
        return new Lookup(null, 1);
      }
      throw e;
    }
  }

  // The request

  /**
   * Tells eBay where the buyer is, which it needs for calculated shipping. Without it the cost is
   * for no place in particular.
   */
  private static void deliverTo(HttpRequest.Builder request, Destination place) {
    if (place == null) {
      return;
    }
    String where =
        "country="
            + place.country()
            + (place.postalCode() == null ? "" : ",zip=" + place.postalCode());
    request.header(
        "X-EBAY-C-ENDUSERCTX",
        "contextualLocation=" + URLEncoder.encode(where, StandardCharsets.UTF_8));
  }

  static String query(SearchCriteria criteria, Map<String, String> settings) {
    String words = criteria.words();
    String kind = criteria.category().word();
    if (!settings.containsKey("categoryId") && kind != null && !names(words, kind)) {
      words = words + " " + kind;
    }
    String cleaned = words.replace('*', ' ').replaceAll("\\s+", " ").strip();
    return cleaned.length() <= LONGEST_QUERY
        ? cleaned
        : cleaned.substring(0, LONGEST_QUERY).strip();
  }

  /** Whether the owner has typed the kind of equipment already, also in the plural. */
  private static boolean names(String words, String kind) {
    return Pattern.compile("\\b" + Pattern.quote(kind) + "s?\\b", Pattern.CASE_INSENSITIVE)
        .matcher(words)
        .find();
  }

  static String filter(SearchCriteria criteria, Map<String, String> settings) {
    List<String> parts = new ArrayList<>();
    if (criteria.hasPrice()) {
      String from = criteria.minPrice() == null ? "" : criteria.minPrice().toPlainString();
      String to = criteria.maxPrice() == null ? "" : criteria.maxPrice().toPlainString();
      parts.add("price:[" + from + ".." + to + "]");
      parts.add("priceCurrency:" + criteria.currency());
    }
    List<String> conditions = EbayConditions.atLeast(criteria.minCondition());
    if (!conditions.isEmpty()) {
      parts.add("conditionIds:{" + String.join("|", conditions) + "}");
    }
    if (!criteria.buyingFormats().isEmpty()) {
      parts.add(
          "buyingOptions:{"
              + criteria.buyingFormats().stream()
                  .map(Enum::name)
                  .sorted()
                  .collect(Collectors.joining("|"))
              + "}");
    }
    if (criteria.itemCountry() != null) {
      parts.add("itemLocationCountry:" + criteria.itemCountry());
    } else if (settings.containsKey(REGION)) {
      parts.add("itemLocationRegion:" + settings.get(REGION));
    }
    if (criteria.shipsToCountry() != null) {
      parts.add("deliveryCountry:" + criteria.shipsToCountry());
      if (criteria.shipsToPostalCode() != null) {
        parts.add("deliveryPostalCode:" + criteria.shipsToPostalCode().replace(" ", ""));
      }
    }
    return String.join(",", parts);
  }

  private static String encode(Map<String, String> query) {
    return query.entrySet().stream()
        .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
        .collect(Collectors.joining("&"));
  }

  private static String currencyOf(String marketplace) {
    return MARKETPLACES.stream()
        .filter(m -> m.id().equals(marketplace))
        .map(Marketplace::currency)
        .findFirst()
        .orElse("USD");
  }

  // The answer

  private static final int MOST_ASPECTS = 60;
  private static final int LONGEST_ASPECT = 120;
  private static final int LONGEST_NOTE = 1000;

  /** Text of strangers, taken only into fields that are shown, never followed. */
  private static Optional<Listing> listing(JsonNode item) {
    String id = text(item, "itemId");
    if (id == null) {
      return Optional.empty();
    }
    JsonNode price = item.hasNonNull("price") ? item.path("price") : item.path("currentBidPrice");
    JsonNode shipping = item.path("shippingOptions").path(0).path("shippingCost");
    Set<BuyingFormat> formats = EnumSet.noneOf(BuyingFormat.class);
    for (JsonNode option : item.path("buyingOptions")) {
      switch (option.asString()) {
        case "FIXED_PRICE" -> formats.add(BuyingFormat.FIXED_PRICE);
        case "AUCTION" -> formats.add(BuyingFormat.AUCTION);
        case "BEST_OFFER" -> formats.add(BuyingFormat.BEST_OFFER);
        default -> {
          // Classified ads and whatever eBay adds later have no format here.
        }
      }
    }
    Instant ends = instant(text(item, "itemEndDate"));
    String status =
        text(item.path("estimatedAvailabilities").path(0), "estimatedAvailabilityStatus");
    Availability availability =
        "OUT_OF_STOCK".equals(status) ? Availability.ENDED : Availability.AVAILABLE;
    ItemCondition condition = EbayConditions.of(text(item, "conditionId"));
    String country = text(item.path("itemLocation"), "country");
    return Optional.of(
        new Listing(
            id,
            Listing.safeAddress(text(item, "itemWebUrl"), PAGES),
            text(item, "title"),
            Listing.safeAddress(text(item.path("image"), "imageUrl"), PICTURES),
            condition,
            text(item, "condition"),
            amount(price),
            currency(price),
            amount(shipping),
            currency(shipping),
            formats,
            country != null && country.length() == 2 ? country : null,
            instant(text(item, "itemCreationDate")),
            ends,
            availability));
  }

  /**
   * Whether eBay lists the item among the cymbals. Another category counts only on the site whose
   * numbers we know; elsewhere it stays open.
   */
  private static ListedAs listedAs(JsonNode item, String marketplace) {
    Set<String> ids = new HashSet<>();
    List<String> names = new ArrayList<>();
    for (JsonNode id : item.path("leafCategoryIds")) {
      ids.add(id.asString());
    }
    for (JsonNode category : item.path("categories")) {
      String id = text(category, "categoryId");
      if (id != null) {
        ids.add(id);
      }
      names.add(text(category, "categoryName"));
    }
    String own = text(item, "categoryId");
    if (own != null) {
      ids.add(own);
    }
    names.add(text(item, "categoryPath"));
    if (!Collections.disjoint(ids, CYMBAL_CATEGORIES)
        || names.stream().anyMatch(name -> name != null && CYMBAL_NAMES.matcher(name).find())) {
      return ListedAs.CYMBALS;
    }
    return ids.isEmpty() || !"EBAY_US".equals(marketplace) ? null : ListedAs.OTHER;
  }

  private static ItemDetails details(JsonNode item) {
    Map<String, String> aspects = new HashMap<>();
    for (JsonNode aspect : item.path("localizedAspects")) {
      String name = text(aspect, "name");
      String value = text(aspect, "value");
      if (name != null && value != null && aspects.size() < MOST_ASPECTS) {
        aspects.putIfAbsent(
            name.strip().toLowerCase(Locale.ROOT), Text.shortened(value, LONGEST_ASPECT));
      }
    }
    for (String field : List.of("brand", "size")) {
      if (text(item, field) != null) {
        aspects.putIfAbsent(field, Text.shortened(text(item, field), LONGEST_ASPECT));
      }
    }
    aspects.values().removeIf(Objects::isNull);
    return new ItemDetails(
        aspects, Text.shortened(text(item, "conditionDescription"), LONGEST_NOTE));
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node.path(field);
    return value.isValueNode() && !value.isNull() ? value.asString() : null;
  }

  private static BigDecimal amount(JsonNode money) {
    String value = text(money, "value");
    if (value == null) {
      return null;
    }
    try {
      BigDecimal amount = new BigDecimal(value);
      return amount.signum() < 0 || amount.precision() - amount.scale() > 12
          ? null
          : amount.setScale(2, java.math.RoundingMode.HALF_UP);
    } catch (NumberFormatException _) {
      return null;
    }
  }

  private static String currency(JsonNode money) {
    String code = text(money, "currency");
    return code != null && code.matches("[A-Z]{3}") ? code : null;
  }

  private static Instant instant(String text) {
    if (text == null) {
      return null;
    }
    try {
      return Instant.parse(text);
    } catch (DateTimeParseException _) {
      return null;
    }
  }

  // Calls

  /**
   * Calls eBay with the token of the application. A token that eBay no longer accepts is replaced
   * once. Nothing eBay writes ends up in an exception: only its numbers.
   */
  private JsonNode call(HttpRequest.Builder request, int calls) {
    if (!properties.configured()) {
      throw new ProviderException(
          Kind.UNAUTHORIZED, "scout_provider_not_configured", "The eBay keys are missing", null, 0);
    }
    HttpResponse<String> response =
        send(request.copy().header("Authorization", "Bearer " + token(false)).GET().build(), calls);
    if (response.statusCode() == 401) {
      response =
          send(
              request.copy().header("Authorization", "Bearer " + token(true)).GET().build(), calls);
    }
    int status = response.statusCode();
    if (status >= 200 && status < 300) {
      return json.readTree(response.body());
    }
    String errors = errorIds(response.body());
    if (status == 404 || errors.contains("11001")) {
      throw new ProviderException(
          Kind.REJECTED, "scout_ebay_gone", "eBay no longer has this item", null, calls);
    }
    if (status == 429) {
      Duration after =
          response
              .headers()
              .firstValue("Retry-After")
              .flatMap(EbayBrowseProvider::seconds)
              .orElse(null);
      throw new ProviderException(
          Kind.RATE_LIMITED,
          "scout_rate_limited",
          "eBay asked to wait before the next call",
          after,
          calls);
    }
    if (status == 401 || status == 403) {
      throw new ProviderException(
          Kind.UNAUTHORIZED,
          "scout_unauthorized",
          "eBay doesn't accept the keys, or this application may not use the Browse API yet",
          null,
          calls);
    }
    if (status >= 500) {
      throw new ProviderException(
          Kind.UNAVAILABLE,
          "scout_unavailable",
          "eBay is not answering right now (" + status + ")",
          null,
          calls);
    }
    throw new ProviderException(
        Kind.REJECTED,
        "scout_rejected",
        "eBay refused the search" + (errors.isEmpty() ? "" : " (error " + errors + ")"),
        null,
        calls);
  }

  private HttpResponse<String> send(HttpRequest request, int calls) {
    try {
      return http.send(request, BodyHandlers.ofString());
    } catch (IOException e) {
      throw new ProviderException(
          Kind.UNAVAILABLE, "scout_unavailable", "eBay could not be reached", null, calls);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ProviderException(
          Kind.UNAVAILABLE, "scout_unavailable", "The call to eBay was interrupted", null, calls);
    }
  }

  /** Only the numbers of eBay's errors, which carry no text of anybody. */
  private String errorIds(String body) {
    try {
      List<String> ids = new ArrayList<>();
      for (JsonNode error : json.readTree(body).path("errors")) {
        JsonNode id = error.path("errorId");
        if (id.isNumber()) {
          ids.add(String.valueOf(id.asLong()));
        }
      }
      return String.join(", ", ids.subList(0, Math.min(3, ids.size())));
    } catch (RuntimeException _) {
      return "";
    }
  }

  private static Optional<Duration> seconds(String header) {
    try {
      return Optional.of(Duration.ofSeconds(Math.clamp(Long.parseLong(header.strip()), 1, 3600)));
    } catch (NumberFormatException _) {
      return Optional.empty();
    }
  }

  /** The application's token, valid for about two hours. Fetched again a minute early. */
  private synchronized String token(boolean renew) {
    Instant now = clock.instant();
    if (!renew && token != null && now.isBefore(token.expiresAt())) {
      return token.value();
    }
    String basic =
        Base64.getEncoder()
            .encodeToString(
                (properties.clientId() + ":" + properties.clientSecret())
                    .getBytes(StandardCharsets.UTF_8));
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(properties.auth() + "/identity/v1/oauth2/token"))
            .header("Authorization", "Basic " + basic)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "grant_type=client_credentials&scope="
                        + URLEncoder.encode(SCOPE, StandardCharsets.UTF_8)))
            .timeout(Duration.ofSeconds(20))
            .build();
    HttpResponse<String> response = send(request, 0);
    if (response.statusCode() == 400 || response.statusCode() == 401) {
      throw new ProviderException(
          Kind.UNAUTHORIZED, "scout_unauthorized", "eBay doesn't accept the keys", null, 0);
    }
    if (response.statusCode() != 200) {
      throw new ProviderException(
          Kind.UNAVAILABLE, "scout_unavailable", "eBay gave no token right now", null, 0);
    }
    JsonNode body = json.readTree(response.body());
    String value = text(body, "access_token");
    if (value == null) {
      throw new ProviderException(
          Kind.UNAVAILABLE, "scout_unavailable", "eBay gave no token", null, 0);
    }
    long seconds = body.path("expires_in").asLong(7200);
    token = new Token(value, now.plusSeconds(Math.max(60, seconds - 60)));
    return value;
  }
}
