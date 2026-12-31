package com.cymbalvault.pricing.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class MarketSearchIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;

  @Autowired AiServiceStub ai;

  private String model;

  @BeforeEach
  void setUp() throws Exception {
    ai.reset();
    jdbc.execute("truncate pricing.market_search");
    jdbc.execute("truncate pricing.expense, pricing.market_rules, pricing.comparable");
    jdbc.execute("truncate pricing.suggestion cascade");
    jdbc.execute("truncate sales.listing, sales.sale cascade");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    String brand = id(send(post("/api/manufacturers"), "{'name':'Meinl'}"));
    model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'HCS','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)));
  }

  private static String offer(String title, String host, int price, String currency, boolean same) {
    return "{\"title\":\"%s\",\"url\":\"https://%s/list\",\"price\":%d,\"currency\":\"%s\",\"used\":true,\"condition\":\"UNKNOWN\",\"sameModel\":%s}"
        .formatted(title, host, price, currency, same);
  }

  private void offers(String... offers) {
    ai.pages =
        List.of("https://shop.mx/list", "https://shop.com.ar/list", "https://reverb.test/list");
    ai.prices = "{\"prices\":[" + String.join(",", offers) + "]}";
  }

  @Test
  void aNewCymbalWithoutHistoryGetsAPriceFromTheMarket() throws Exception {
    offers(
        offer("One", "shop.mx", 2000, "MXN", true),
        offer("Two", "shop.mx", 2400, "MXN", true),
        offer("Similar", "shop.mx", 2100, "MXN", false),
        offer("Argentina", "shop.com.ar", 90000, "MXN", true),
        offer("Dollars", "reverb.test", 90, "USD", true));
    String cymbal = register();
    String twin = register();
    worker.drain();

    assertThat(ai.priceSearches).as("one for both").hasSize(1);
    assertThat(ai.priceSearches.getFirst()).contains("Meinl HCS Ride, 20 inches, ride");
    mvc.perform(get("/api/cymbals/" + cymbal + "/price-suggestions"))
        .andExpect(jsonPath("$[0].market").value("MEXICO"))
        .andExpect(jsonPath("$[0].research.available").value(true))
        .andExpect(jsonPath("$[0].research.searching").value(false))
        .andExpect(jsonPath("$[0].research.found").value(3))
        .andExpect(jsonPath("$[0].prices.length()").value(3))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.price").value(2100))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.confidence").value("LOW"))
        .andExpect(jsonPath("$[1].research").doesNotExist())
        .andExpect(jsonPath("$[1].prices.length()").value(0));
    waiting()
        .andExpect(
            jsonPath("$[?(@.cymbalId=='" + twin + "' && @.currency=='MXN')].searching")
                .value(false));
    assertThat(jdbc.queryForObject("select count(*) from sales.listing", Long.class)).isZero();
    assertThat(jdbc.queryForObject("select count(*) from pricing.decision", Long.class)).isZero();
  }

  @Test
  void itSearchesAgainOnlyWhenTheOwnerAsksAndRespectsWhatTheyRemoved() throws Exception {
    offers(
        offer("One", "shop.mx", 2000, "MXN", true),
        offer("Two", "shop.mx", 2100, "MXN", true),
        offer("Wrong", "shop.mx", 9000, "MXN", true));
    String cymbal = register();
    worker.drain();
    decide(cymbal, "ACCEPTED");
    register();
    worker.drain();
    assertThat(ai.priceSearches).hasSize(1);

    List<String> wrong = JsonPath.read(body(prices(cymbal)), "$[0].prices[?(@.title=='Wrong')].id");
    mvc.perform(delete("/api/market-prices/" + wrong.getFirst()).with(csrfCookie()))
        .andExpect(status().isNoContent());
    offers(
        offer("One", "shop.mx", 2000, "MXN", true),
        offer("Three", "shop.mx", 2200, "MXN", true),
        offer("Four", "shop.mx", 2300, "MXN", true),
        offer("Wrong", "shop.mx", 9000, "MXN", true));
    send(post("/api/cymbals/" + cymbal + "/market-searches"), "{}")
        .andExpect(status().isAccepted());
    prices(cymbal).andExpect(jsonPath("$[0].research.searching").value(true));
    worker.drain();
    // The accepted price stays in the history, and the owner decides on the new one.
    prices(cymbal)
        .andExpect(jsonPath("$[0].prices.length()").value(3))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.price").value(2200))
        .andExpect(jsonPath("$[0].suggestions[0].decision").doesNotExist())
        .andExpect(jsonPath("$[0].suggestions[1].decision.kind").value("ACCEPTED"));
  }

  @Test
  void ownSalesNeedNoSearchAndAFailedOneIsSaid() throws Exception {
    String cymbal = register();
    enter(cymbal, "2000");
    enter(cymbal, "2200");
    worker.drain();
    assertThat(ai.priceSearches).isEmpty();

    ai.searchStatus = 401;
    send(post("/api/cymbals/" + cymbal + "/market-searches"), "{}")
        .andExpect(status().isAccepted());
    worker.drain();
    prices(cymbal)
        .andExpect(jsonPath("$[0].research.failed").value(true))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.price").value(2100));
    mvc.perform(
            post("/api/cymbals/" + cymbal + "/market-searches")
                .with(csrfCookie())
                .with(anonymous()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void whoeverWaitsForTheSearchSeesItsPriceAsSoonAsItEnds() throws Exception {
    offers(
        offer("One", "shop.mx", 2000, "MXN", true),
        offer("Two", "shop.mx", 2100, "MXN", true),
        offer("Three", "shop.mx", 2200, "MXN", true));
    String cymbal = register();
    String mexico = "$[?(@.cymbalId=='" + cymbal + "' && @.currency=='MXN')]";
    worker.drain(OutboxHandler.Queue.QUICK);
    waiting().andExpect(jsonPath(mexico + ".searching").value(true));

    worker.drain(OutboxHandler.Queue.RESEARCH);
    waiting()
        .andExpect(jsonPath(mexico + ".searching").value(false))
        .andExpect(jsonPath(mexico + ".suggestion.price").value(2100.0));
  }

  private ResultActions prices(String cymbal) throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbal + "/price-suggestions"))
        .andExpect(status().isOk());
  }

  private void decide(String cymbal, String kind) throws Exception {
    String latest = JsonPath.read(body(prices(cymbal)), "$[0].suggestions[0].suggestion.id");
    send(post("/api/price-suggestions/" + latest + "/decision"), "{'kind':'" + kind + "'}")
        .andExpect(status().isNoContent());
  }

  private String register() throws Exception {
    String cymbal =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
    // The other suggestions of the tests are made later.
    jdbc.update(
        "delete from pricing.decision"
            + " where suggestion_id in (select id from pricing.suggestion where cymbal_id = ?::uuid)",
        cymbal);
    jdbc.update("delete from pricing.suggestion where cymbal_id = ?::uuid", cymbal);
    return cymbal;
  }

  private void enter(String cymbal, String price) throws Exception {
    send(
            post("/api/cymbals/" + cymbal + "/market-prices"),
            "{'market':'MEXICO','kind':'SOLD','title':'Shop','price':%s,'seenOn':'2026-01-02'}"
                .formatted(price))
        .andExpect(status().isCreated());
  }

  private ResultActions waiting() throws Exception {
    return mvc.perform(get("/api/price-suggestions/waiting")).andExpect(status().isOk());
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String id(ResultActions result) throws Exception {
    return JsonPath.read(body(result.andExpect(status().isCreated())), "$.id");
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
