package com.cymbalvault.pricing.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.sql.DataSource;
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
class PricingApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  private String cymbal;

  @BeforeEach
  void setUp() throws Exception {
    jdbc.execute("truncate pricing.expense, pricing.market_rules");
    jdbc.execute("truncate sales.listing, sales.sale cascade");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    String brand = id(send(post("/api/manufacturers"), "{'name':'Meinl'}"));
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'HCS','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)));
    cymbal =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
    rate("USD", "MXN", "2026-01-02", "20");
    rate("MXN", "USD", "2026-02-03", "0.05");
  }

  private void rate(String from, String to, String day, String rate) {
    jdbc.update(
        "insert into currency.rate (from_currency, to_currency, asked_for, rate, rate_date, source)"
            + " values (?, ?, ?::date, ?::numeric, ?::date, 'test')",
        from,
        to,
        day,
        rate,
        day);
  }

  @Test
  void eachMarketHasItsOwnFiguresAndOnlyCostsAreConverted() throws Exception {
    pricing()
        .andExpect(jsonPath("$.markets.length()").value(2))
        .andExpect(jsonPath("$.markets[0].cost.total").doesNotExist());
    buy(
        "{'source':'EBAY','acquiredOn':'2026-01-02','currency':'USD','price':50,'shipping':10,'feesAndTaxes':0}");
    String repair =
        id(
            spend("{'spentOn':'2026-02-03','purpose':'Polishing','amount':200,'currency':'MXN'}")
                .andExpect(status().isCreated()));
    rules("MEXICO", "{'feePercent':10,'shipping':0,'otherCosts':0,'minimumMarginPercent':20}")
        .andExpect(status().isNoContent());
    String listing = id(send(post("/api/cymbals/" + cymbal + "/listings"), ""));
    send(
            put("/api/listings/" + listing),
            "{'version':0,'title':'Ride','price':2000,'currency':'MXN','photos':[]}")
        .andExpect(status().isNoContent());
    pricing()
        .andExpect(jsonPath("$.markets[0].currency").value("MXN"))
        .andExpect(jsonPath("$.markets[0].cost.total.amount").value(1400))
        .andExpect(jsonPath("$.markets[0].cost.complete").value(true))
        .andExpect(jsonPath("$.markets[0].cost.lines[0].rate").value(20))
        .andExpect(jsonPath("$.markets[0].cost.lines[0].rateDate").value("2026-01-02"))
        .andExpect(jsonPath("$.markets[0].cost.lines[1].purpose").value("Polishing"))
        .andExpect(jsonPath("$.markets[0].profit.gross").value(600))
        .andExpect(jsonPath("$.markets[0].profit.marginPercent").value(30))
        .andExpect(jsonPath("$.markets[0].profit.markupPercent").value(42.9))
        .andExpect(jsonPath("$.markets[0].profit.net").value(400))
        .andExpect(jsonPath("$.markets[0].lowestPrice.amount").value(2000))
        .andExpect(jsonPath("$.markets[1].currency").value("USD"))
        .andExpect(jsonPath("$.markets[1].cost.total.amount").value(70))
        .andExpect(jsonPath("$.markets[1].asking").doesNotExist())
        .andExpect(jsonPath("$.markets[1].profit").doesNotExist())
        .andExpect(jsonPath("$.markets[1].lowestPrice").doesNotExist());

    tryOut("UNITED_STATES", "100")
        .andExpect(jsonPath("$.gross").value(30))
        .andExpect(jsonPath("$.price.currency").value("USD"))
        .andExpect(jsonPath("$.net").doesNotExist())
        .andExpect(jsonPath("$.sellingCostsComplete").value(false));
    assertCode(tryOut("MEXICO", "0"), 422, "price_zero");

    send(delete("/api/expenses/" + repair), "").andExpect(status().isNoContent());
    assertCode(send(delete("/api/expenses/" + repair), ""), 404, "expense_not_found");
    pricing()
        .andExpect(jsonPath("$.expenses").isEmpty())
        .andExpect(jsonPath("$.markets[0].cost.total.amount").value(1200));
  }

  @Test
  void aSaleShowsWhatWasReallyEarned() throws Exception {
    buy("{'source':'EBAY','acquiredOn':'2026-01-02','currency':'USD','price':50}");
    send(
            post("/api/cymbals/" + cymbal + "/sales"),
            "{'soldOn':'2026-03-01','price':1500,'currency':'MXN','fees':100}")
        .andExpect(status().isCreated());
    pricing()
        .andExpect(jsonPath("$.sales[0].cost.total.amount").value(1000))
        .andExpect(jsonPath("$.sales[0].cost.complete").value(false))
        .andExpect(jsonPath("$.sales[0].profit.gross").value(500))
        .andExpect(jsonPath("$.sales[0].profit.net").value(400))
        .andExpect(jsonPath("$.sales[0].profit.sellingCostsComplete").value(false));
  }

  @Test
  void whatIsNotBoughtYetHasAProfitToo() throws Exception {
    String asked = "/api/pricing/markets/MEXICO/profit?cost=1600&price=1500&price=2400";
    mvc.perform(get(asked))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.profits[0].gross").value(-100))
        .andExpect(jsonPath("$.profits[1].gross").value(800))
        .andExpect(jsonPath("$.profits[1].net").doesNotExist())
        .andExpect(jsonPath("$.lowestPrice").doesNotExist());
    rules("MEXICO", "{'feePercent':10,'shipping':100,'otherCosts':0,'minimumProfit':550}")
        .andExpect(status().isNoContent());
    mvc.perform(get(asked))
        .andExpect(jsonPath("$.profits[1].sellingCosts").value(340))
        .andExpect(jsonPath("$.profits[1].net").value(460))
        .andExpect(jsonPath("$.lowestPrice.amount").value(2500));
    assertCode(
        mvc.perform(get("/api/pricing/markets/MEXICO/profit?cost=1600&price=0")),
        422,
        "price_zero");
    mvc.perform(get(asked).with(anonymous())).andExpect(status().isUnauthorized());
  }

  @Test
  void withoutACostThereIsNoProfit() throws Exception {
    assertCode(tryOut("MEXICO", "100"), 422, "cost_unknown");
    buy("{'source':'GIFT'}");
    assertCode(tryOut("MEXICO", "100"), 422, "cost_unknown");
    assertCode(rules("MEXICO", "{'feePercent':100}"), 422, "percent_invalid");
    spend("{'spentOn':'2099-01-01','purpose':'x','amount':1,'currency':'MXN'}")
        .andExpect(status().isBadRequest());
  }

  @Test
  void lookingOftenKeepsNoDatabaseConnection() throws Exception {
    HikariPoolMXBean pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
    for (int i = 0; i <= pool.getTotalConnections(); i++) {
      pricing();
    }
    // Background jobs may use one for a moment.
    await().atMost(Duration.ofSeconds(5)).until(() -> pool.getActiveConnections() == 0);
  }

  @Test
  void visitorsSeeNoneOfIt() throws Exception {
    mvc.perform(get("/api/cymbals/" + cymbal + "/pricing").with(anonymous()))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/api/pricing/markets").with(anonymous())).andExpect(status().isUnauthorized());
  }

  private ResultActions pricing() throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbal + "/pricing")).andExpect(status().isOk());
  }

  private ResultActions tryOut(String market, String price) throws Exception {
    return mvc.perform(
        get("/api/cymbals/" + cymbal + "/pricing/" + market + "/profit?price=" + price));
  }

  private void buy(String purchase) throws Exception {
    send(post("/api/cymbals/" + cymbal + "/acquisitions"), purchase)
        .andExpect(status().isCreated());
  }

  private ResultActions spend(String expense) throws Exception {
    return send(post("/api/cymbals/" + cymbal + "/expenses"), expense);
  }

  private ResultActions rules(String market, String rules) throws Exception {
    return send(put("/api/pricing/markets/" + market), rules);
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static void assertCode(ResultActions result, int status, String code) throws Exception {
    result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
  }

  private static String id(ResultActions result) throws Exception {
    return JsonPath.read(body(result.andExpect(status().isCreated())), "$.id");
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
