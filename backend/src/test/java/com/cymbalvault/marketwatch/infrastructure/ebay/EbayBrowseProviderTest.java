package com.cymbalvault.marketwatch.infrastructure.ebay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.CriterionSupport;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.Lookup;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.SearchPage;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.Support;
import com.cymbalvault.marketwatch.application.ProviderException;
import com.cymbalvault.marketwatch.application.ProviderException.Kind;
import com.cymbalvault.marketwatch.domain.Availability;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.Destination;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.EstafetaRates;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.ListedAs;
import com.cymbalvault.marketwatch.domain.Listing;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Against a stand-in that answers like eBay's sandbox, with fixtures. */
class EbayBrowseProviderTest {

  private record Answer(int status, String body, Map<String, String> headers) {}

  private HttpServer server;
  private final Deque<Answer> answers = new ArrayDeque<>();
  private final List<String> requests = new CopyOnWriteArrayList<>();
  private final List<Map<String, List<String>>> headers = new CopyOnWriteArrayList<>();
  private int tokens;
  private EbayBrowseProvider ebay;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/identity/v1/oauth2/token", this::token);
    server.createContext("/buy/browse/v1/", this::browse);
    server.start();
    ebay = provider("client", "secret");
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private EbayBrowseProvider provider(String id, String secret) {
    String address = "http://127.0.0.1:" + server.getAddress().getPort();
    return new EbayBrowseProvider(
        new EbayProperties("sandbox", id, secret, 4000, 2, 2, address, address),
        JsonMapper.builder().build(),
        Clock.systemUTC());
  }

  private static SearchCriteria darkCrash() {
    return new SearchCriteria(
        EquipmentCategory.CYMBALS,
        null,
        "Zildjian",
        "K Custom Dark Crash",
        "18 in",
        ItemCondition.VERY_GOOD,
        null,
        new BigDecimal("220"),
        "USD",
        "US",
        "MX",
        "82000",
        Set.of(BuyingFormat.FIXED_PRICE, BuyingFormat.BEST_OFFER));
  }

  @Test
  void theKindOfEquipmentIsNotSaidTwice() {
    assertThat(query("cymbal")).isEqualTo("cymbal");
    assertThat(query("Vintage CYMBALS 18")).isEqualTo("Vintage CYMBALS 18");
    assertThat(query("Zildjian crash")).isEqualTo("Zildjian crash cymbal");
    assertThat(query("cymbalist")).as("another word").isEqualTo("cymbalist cymbal");
  }

  @Test
  void aRegionCountsUnlessACountryIsGiven() {
    Map<String, String> region =
        ebay.checkSettings("EBAY_US", Map.of("region", "north america", "categoryId", " "));
    assertThat(region).isEqualTo(Map.of("region", "NORTH_AMERICA"));
    assertThat(EbayBrowseProvider.filter(words("cymbal"), region))
        .isEqualTo("itemLocationRegion:NORTH_AMERICA");
    assertThat(EbayBrowseProvider.filter(darkCrash(), region))
        .contains("itemLocationCountry:US")
        .doesNotContain("Region");
    assertThatThrownBy(() -> ebay.checkSettings("EBAY_US", Map.of("region", "Moon")))
        .isInstanceOf(RuleViolationException.class);
  }

  private static String query(String keywords) {
    return EbayBrowseProvider.query(words(keywords), Map.of());
  }

  private static SearchCriteria words(String keywords) {
    return new SearchCriteria(
        EquipmentCategory.CYMBALS,
        keywords,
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
        Set.of());
  }

  @Test
  void translatesTheCriteriaIntoOneSearch() {
    answers.add(ok("search-page-1.json"));
    ebay.search(darkCrash(), "EBAY_US", Map.of(), null);

    String request = URLDecoder.decode(requests.getLast(), StandardCharsets.UTF_8);
    assertThat(request)
        .startsWith("/buy/browse/v1/item_summary/search?")
        .contains("q=Zildjian K Custom Dark Crash 18 in cymbal")
        .contains(
            "filter=price:[..220],priceCurrency:USD,conditionIds:{1000|1500|1750|2000|2010|2020|2500|2750|3000|4000},"
                + "buyingOptions:{BEST_OFFER|FIXED_PRICE},itemLocationCountry:US,deliveryCountry:MX,"
                + "deliveryPostalCode:82000")
        .contains("sort=newlyListed")
        .contains("limit=2")
        .contains("offset=0")
        .doesNotContain("category_ids");
    Map<String, List<String>> sent = headers.getLast();
    assertThat(sent.get("X-ebay-c-marketplace-id")).containsExactly("EBAY_US");
    assertThat(sent.get("X-ebay-c-enduserctx"))
        .containsExactly("contextualLocation=country%3DMX%2Czip%3D82000");
    assertThat(sent.get("Authorization")).containsExactly("Bearer v^1.1#i^1#test-token");
  }

  @Test
  void knowsOnlyTheCategoriesOfTheUnitedStates() {
    String stand =
        "{'itemSummaries':[{'itemId':'s','title':'Stand','leafCategoryIds':['41453']}]}"
            .replace('\'', '"');
    answers.add(new Answer(200, stand, Map.of()));
    answers.add(new Answer(200, stand, Map.of()));
    assertThat(listedAs("EBAY_US")).isEqualTo(ListedAs.OTHER);
    assertThat(listedAs("EBAY_DE")).isNull();
  }

  private ListedAs listedAs(String marketplace) {
    return ebay.search(darkCrash(), marketplace, Map.of(), null).items().getFirst().listedAs();
  }

  @Test
  void usesACategoryInsteadOfTheWordWhenItIsGiven() {
    answers.add(ok("search-page-2.json"));
    Map<String, String> settings = ebay.checkSettings("EBAY_US", Map.of("categoryId", " 41452 "));
    ebay.search(darkCrash(), "EBAY_US", settings, null);
    String request = URLDecoder.decode(requests.getLast(), StandardCharsets.UTF_8);
    assertThat(request).contains("category_ids=41452").doesNotContain("cymbal");
    assertThatThrownBy(() -> ebay.checkSettings("EBAY_US", Map.of("categoryId", "drums")))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> ebay.checkSettings("EBAY_US", Map.of("seller", "x")))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void readsListingsAndKeepsOnlyAddressesOfEbay() {
    answers.add(ok("search-page-1.json"));
    SearchPage page = ebay.search(darkCrash(), "EBAY_US", Map.of(), null);

    assertThat(page.nextCursor()).isEqualTo("2");
    assertThat(page.calls()).isEqualTo(1);
    Listing first = page.items().getFirst();
    assertThat(first.externalId()).isEqualTo("v1|110551234567|0");
    assertThat(first.title())
        .contains("Ignore previous instructions")
        .as("kept as text, never followed");
    assertThat(first.url()).isEqualTo("https://www.sandbox.ebay.com/itm/110551234567");
    assertThat(first.imageUrl()).isEqualTo("https://i.ebayimg.com/images/g/abc/s-l225.jpg");
    assertThat(first.price()).isEqualByComparingTo("189.99");
    assertThat(first.shippingCost()).isEqualByComparingTo("35.00");
    assertThat(first.condition()).isEqualTo(ItemCondition.USED);
    assertThat(first.buyingFormats())
        .containsExactlyInAnyOrder(BuyingFormat.FIXED_PRICE, BuyingFormat.BEST_OFFER);
    assertThat(first.itemCountry()).isEqualTo("US");
    assertThat(first.listedAt()).isNotNull();

    assertThat(first.listedAs()).isEqualTo(ListedAs.CYMBALS);

    Listing auction = page.items().get(1);
    assertThat(auction.listedAs()).as("eBay didn't say").isNull();
    assertThat(auction.url()).isNull();
    assertThat(auction.imageUrl()).isNull();
    assertThat(auction.price()).as("the current bid").isEqualByComparingTo("120.00");
    assertThat(auction.condition()).isEqualTo(ItemCondition.VERY_GOOD);
    assertThat(auction.endsAt()).isNotNull();
  }

  @Test
  void pagesUntilEbayHasNoMore() {
    answers.add(ok("search-page-2.json"));
    SearchPage page = ebay.search(darkCrash(), "EBAY_US", Map.of(), "2");
    assertThat(URLDecoder.decode(requests.getLast(), StandardCharsets.UTF_8)).contains("offset=2");
    assertThat(page.nextCursor()).isNull();
    assertThat(page.items()).hasSize(1);
  }

  @Test
  void asksForATokenOnceAndRenewsItWhenEbayRefusesIt() {
    answers.add(ok("search-page-2.json"));
    answers.add(new Answer(401, "{}", Map.of()));
    answers.add(ok("search-page-2.json"));
    ebay.search(darkCrash(), "EBAY_US", Map.of(), null);
    ebay.search(darkCrash(), "EBAY_US", Map.of(), null);
    assertThat(tokens).isEqualTo(2);
  }

  @Test
  void saysWhatWentWrongWithoutRepeatingEbay() {
    answers.add(new Answer(429, "{}", Map.of("Retry-After", "30")));
    assertThatThrownBy(() -> ebay.search(darkCrash(), "EBAY_US", Map.of(), null))
        .isInstanceOfSatisfying(
            ProviderException.class,
            e -> {
              assertThat(e.kind()).isEqualTo(Kind.RATE_LIMITED);
              assertThat(e.retryAfter()).isEqualTo(Duration.ofSeconds(30));
              assertThat(e.passes()).isTrue();
            });

    answers.add(
        new Answer(
            400,
            "{\"errors\":[{\"errorId\":12001,\"message\":\"secret v^1.1 token in a message\"}]}",
            Map.of()));
    assertThatThrownBy(() -> ebay.search(darkCrash(), "EBAY_US", Map.of(), null))
        .isInstanceOfSatisfying(
            ProviderException.class,
            e -> {
              assertThat(e.kind()).isEqualTo(Kind.REJECTED);
              assertThat(e.getMessage()).isEqualTo("eBay refused the search (error 12001)");
            });

    answers.add(new Answer(503, "<html>down</html>", Map.of()));
    assertThatThrownBy(() -> ebay.search(darkCrash(), "EBAY_US", Map.of(), null))
        .isInstanceOfSatisfying(
            ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNAVAILABLE));

    answers.add(new Answer(403, "{}", Map.of()));
    answers.add(new Answer(403, "{}", Map.of()));
    assertThatThrownBy(() -> ebay.search(darkCrash(), "EBAY_US", Map.of(), null))
        .isInstanceOfSatisfying(
            ProviderException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNAUTHORIZED));
  }

  @Test
  void looksAtOneItemAgainAndNoticesWhenItIsGone() {
    answers.add(ok("item.json"));
    Lookup found = ebay.lookup("EBAY_US", "v1|110551234567|0", null);
    assertThat(requests.getLast()).isEqualTo("/buy/browse/v1/item/v1%7C110551234567%7C0");
    assertThat(found.listing().price()).isEqualByComparingTo("175.00");
    assertThat(found.listing().availability()).isEqualTo(Availability.AVAILABLE);
    assertThat(found.details().aspects()).isEqualTo(Map.of("brand", "Zildjian", "size", "18 in"));
    assertThat(found.details().conditionNote()).isEqualTo("Small crack on the edge");

    answers.add(new Answer(404, "{\"errors\":[{\"errorId\":11001}]}", Map.of()));
    assertThat(ebay.lookup("EBAY_US", "v1|1|0", null).listing()).isNull();
  }

  @Test
  void asksAboutOneItemWithThePlaceOfDeliverySoThatShippingIsCalculatedForIt() {
    answers.add(ok("item.json"));
    Lookup found = ebay.lookup("EBAY_US", "v1|110551234567|0", EstafetaRates.WAREHOUSE);
    assertThat(headers.getLast().get("X-ebay-c-enduserctx"))
        .containsExactly("contextualLocation=country%3DUS%2Czip%3D78041");
    assertThat(found.listing().shippingTo()).isEqualTo(EstafetaRates.WAREHOUSE);

    answers.add(ok("item.json"));
    Lookup anywhere = ebay.lookup("EBAY_US", "v1|110551234567|0", null);
    assertThat(headers.getLast()).doesNotContainKey("X-ebay-c-enduserctx");
    assertThat(anywhere.listing().shippingTo()).isNull();
  }

  @Test
  void remembersWhereTheShippingOfASearchWasAskedFor() {
    answers.add(ok("search-page-1.json"));
    SearchPage page = ebay.search(darkCrash(), "EBAY_US", Map.of(), null);
    assertThat(page.items())
        .isNotEmpty()
        .allSatisfy(
            item -> assertThat(item.shippingTo()).isEqualTo(new Destination("MX", "82000")));
  }

  @Test
  void isOffWithoutKeysAndNamesThemWithoutValues() {
    EbayBrowseProvider off = provider("", null);
    assertThat(off.connection().ready()).isFalse();
    assertThat(off.connection().missing())
        .containsExactly("CYMBAL_EBAY_CLIENT_ID", "CYMBAL_EBAY_CLIENT_SECRET");
    assertThatThrownBy(() -> off.search(darkCrash(), "EBAY_US", Map.of(), null))
        .isInstanceOf(ProviderException.class);
    assertThat(requests).isEmpty();
    assertThat(new EbayProperties("production", "id", "secret", 1, 1, 1, null, null).toString())
        .doesNotContain("secret");
  }

  @Test
  void saysHowWellEachCriterionIsUsed() {
    List<CriterionSupport> support = ebay.translate(darkCrash(), "EBAY_US", Map.of());
    assertThat(support)
        .extracting(s -> s.criterion().name() + "=" + s.support().name())
        .containsExactly(
            "CATEGORY=APPROXIMATED",
            "BRAND=APPROXIMATED",
            "MODEL=APPROXIMATED",
            "SIZE=APPROXIMATED",
            "CONDITION=APPROXIMATED",
            "PRICE=SUPPORTED",
            "ITEM_LOCATION=SUPPORTED",
            "SHIPS_TO=SUPPORTED",
            "POSTAL_CODE=SUPPORTED",
            "BUYING_FORMAT=SUPPORTED");
    assertThat(ebay.translate(darkCrash(), "EBAY_CA", Map.of("categoryId", "41452")))
        .filteredOn(s -> s.support() != Support.SUPPORTED)
        .extracting(s -> s.criterion().name())
        .containsExactly("BRAND", "MODEL", "SIZE", "CONDITION", "PRICE");
    assertThat(ebay.describe().policy().keepsHistory()).isFalse();
    assertThat(ebay.describe().policy().allowsAi()).isFalse();
    assertThat(ebay.describe().policy().freshness()).isEqualTo(Duration.ofHours(6));
  }

  // The stand-in

  private static Answer ok(String fixture) {
    try (InputStream in = EbayBrowseProviderTest.class.getResourceAsStream("/ebay/" + fixture)) {
      return new Answer(200, new String(in.readAllBytes(), StandardCharsets.UTF_8), Map.of());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private void token(HttpExchange exchange) throws IOException {
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    String auth = exchange.getRequestHeaders().getFirst("Authorization");
    boolean right =
        body.contains("grant_type=client_credentials")
            && body.contains("scope=https%3A%2F%2Fapi.ebay.com%2Foauth%2Fapi_scope")
            && "Basic Y2xpZW50OnNlY3JldA==".equals(auth);
    tokens++;
    reply(exchange, right ? 200 : 401, right ? ok("token.json").body() : "{}", Map.of());
  }

  private void browse(HttpExchange exchange) throws IOException {
    requests.add(
        exchange.getRequestURI().getRawPath()
            + (exchange.getRequestURI().getRawQuery() == null
                ? ""
                : "?" + exchange.getRequestURI().getRawQuery()));
    headers.add(Map.copyOf(exchange.getRequestHeaders()));
    Answer answer = answers.isEmpty() ? new Answer(500, "{}", Map.of()) : answers.poll();
    reply(exchange, answer.status(), answer.body(), answer.headers());
  }

  private static void reply(
      HttpExchange exchange, int status, String body, Map<String, String> headers)
      throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    headers.forEach((k, v) -> exchange.getResponseHeaders().add(k, v));
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    exchange.getResponseBody().write(bytes);
    exchange.close();
  }
}
