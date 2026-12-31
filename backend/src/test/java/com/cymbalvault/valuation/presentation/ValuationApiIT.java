package com.cymbalvault.valuation.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.RateServiceStub;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.cymbalvault.valuation.api.ValuationRecorded;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class ValuationApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;
  @Autowired OutboxWorker worker;
  @Autowired RateServiceStub rates;

  private String model;
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute("truncate valuation.estimate cascade");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    rates.requests.clear();
    rates.down = false;
    String brand = id(send(post("/api/manufacturers"), "{'name':'Paiste'}"));
    model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'2002','name':'Crash','type':'CRASH','diameterInches':18}"
                    .formatted(brand)));
    cymbal = cymbal();
  }

  @Test
  void keepsEveryEstimateWithItsEvidence() throws Exception {
    value(cymbal, 200, "EUR", "2024-05-17");
    id(
        send(
            post("/api/cymbals/" + cymbal + "/valuations"),
            """
            {'amount':260,'currency':'EUR','valuedOn':'2025-05-17','method':'COMPARABLE_LISTINGS',
             'confidence':'HIGH','notes':'Rising','listings':[{'title':'2002 Crash','kind':'SOLD',
             'url':'https://shop.example/1','price':280,'currency':'USD','seenOn':'2025-05-16'}]}
            """));
    // Entered last, but about an earlier day.
    value(cymbal, 150, "EUR", "2020-01-01");

    of(cymbal)
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[0].amount.amount").value(260))
        .andExpect(jsonPath("$[0].listings[0].price.currency").value("USD"))
        .andExpect(jsonPath("$[0].listings[0].kind").value("SOLD"))
        .andExpect(jsonPath("$[1].amount.amount").value(200))
        .andExpect(jsonPath("$[2].amount.amount").value(150));
    assertThat(events.stream(ValuationRecorded.class)).hasSize(3);
    report("EUR");
    summary().andExpect(jsonPath("$.collectionValue").value(260));
  }

  @Test
  void comparesOnlyCymbalsWithBothFigures() throws Exception {
    String valuedOnly = cymbal();
    String boughtOnly = cymbal();
    String priceUnknown = cymbal();
    buy(cymbal, "'currency':'EUR','price':100");
    buy(boughtOnly, "'currency':'EUR','price':1000");
    buy(priceUnknown, "'notes':'Forgot the price'");
    value(cymbal, 150, "EUR", "2024-05-17");
    value(valuedOnly, 70, "EUR", "2024-05-17");
    value(priceUnknown, 30, "EUR", "2024-05-17");
    summary()
        .andExpect(jsonPath("$.collectionValue").isEmpty())
        .andExpect(jsonPath("$.comparison").isEmpty());

    report("EUR");
    summary()
        .andExpect(jsonPath("$.collectionValue").value(250))
        .andExpect(jsonPath("$.estimated").value(3))
        .andExpect(jsonPath("$.cymbals").value(4))
        .andExpect(jsonPath("$.comparison.cymbals").value(1))
        .andExpect(jsonPath("$.comparison.paid").value(100))
        .andExpect(jsonPath("$.comparison.estimated").value(150))
        .andExpect(jsonPath("$.notEstimated.length()").value(1))
        .andExpect(jsonPath("$.notEstimated[0].id").value(boughtOnly));

    send(post("/api/cymbals/" + cymbal + "/archive"), "{'reason':'SOLD'}");
    summary()
        .andExpect(jsonPath("$.collectionValue").value(100))
        .andExpect(jsonPath("$.comparison.cymbals").value(0));
    assertCode(
        send(post("/api/cymbals/" + cymbal + "/valuations"), estimate(1, "EUR", "2024-05-17")),
        422,
        "cymbal_archived");
  }

  @Test
  void convertsAtTheRateOfTheDayOfTheEstimate() throws Exception {
    report("EUR");
    String dollars = value(cymbal, 100, "USD", "2024-05-19");
    summary()
        .andExpect(jsonPath("$.incomplete").value(1))
        .andExpect(jsonPath("$.values[0].latest.reporting.state").value("WAITING"));
    worker.drain();
    of(cymbal)
        .andExpect(jsonPath("$[0].amount.amount").value(100))
        .andExpect(jsonPath("$[0].reporting.state").value("CONVERTED"))
        .andExpect(jsonPath("$[0].reporting.amount.amount").value(92.22))
        .andExpect(jsonPath("$[0].reporting.rateDate").value("2024-05-17"));
    report("JPY");
    worker.drain();
    of(cymbal).andExpect(jsonPath("$[0].reporting.amount.amount").value(15573));

    send(delete("/api/valuations/" + dollars), "").andExpect(status().isNoContent());
    of(cymbal).andExpect(jsonPath("$").isEmpty());
    assertCode(send(delete("/api/valuations/" + dollars), ""), 404, "valuation_not_found");
  }

  @Test
  void missingRateIsReportedAndCanBeLookedUpAgain() throws Exception {
    report("EUR");
    rates.down = true;
    String id = value(cymbal, 100, "USD", "2024-05-17");
    for (int attempt = 0; attempt < 5; attempt++) {
      jdbc.update("update messaging.outbox set available_at = now() - interval '1 second'");
      worker.drain();
    }
    of(cymbal)
        .andExpect(jsonPath("$[0].reporting.state").value("UNAVAILABLE"))
        .andExpect(
            jsonPath("$[0].reporting.problem")
                .value("The exchange rate service could not be reached"));
    rates.down = false;
    send(post("/api/valuations/" + id + "/conversion/retry"), "").andExpect(status().isNoContent());
    worker.drain();
    of(cymbal).andExpect(jsonPath("$[0].reporting.amount.amount").value(92.22));
  }

  @Test
  void suggestsTheMiddleOfComparableListingsWithoutSaving() throws Exception {
    String listing =
        "{'title':'Crash','kind':'%s','price':%s,'currency':'%s','seenOn':'2024-05-17'}";
    String listings =
        String.join(
            ",",
            listing.formatted("SOLD", "100", "EUR"),
            listing.formatted("ASKED", "900", "EUR"),
            // 200 / 1.0844 = 184.43
            listing.formatted("ASKED", "200", "USD"),
            listing.formatted("SOLD", "120", "EUR"),
            // Nobody publishes this rate.
            listing.formatted("SOLD", "5", "DEM"));
    send(post("/api/valuations/estimate"), "{'currency':'EUR','listings':[" + listings + "]}")
        .andExpect(status().isOk())
        // Between 120 and 184.43, half up.
        .andExpect(jsonPath("$.amount.amount").value(152.22))
        .andExpect(jsonPath("$.lowest.amount").value(100))
        .andExpect(jsonPath("$.highest.amount").value(900))
        .andExpect(jsonPath("$.used").value(4))
        .andExpect(jsonPath("$.asked").value(2))
        .andExpect(jsonPath("$.leftOut").value(1));
    of(cymbal).andExpect(jsonPath("$").isEmpty());
    assertCode(
        send(
            post("/api/valuations/estimate"),
            "{'currency':'EUR','listings':[" + listing.formatted("SOLD", "5", "DEM") + "]}"),
        422,
        "listings_not_convertible");
  }

  @Test
  void refusesFutureAndUnfoundedEstimates() throws Exception {
    String path = "/api/cymbals/" + cymbal + "/valuations";
    send(post(path), estimate(1, "EUR", "2999-01-01")).andExpect(status().isBadRequest());
    send(post(path), estimate(-1, "EUR", "2024-05-17")).andExpect(status().isBadRequest());
    assertCode(send(post(path), estimate(1, "???", "2024-05-17")), 422, "currency_unknown");
    assertCode(
        send(
            post(path),
            estimate(1, "EUR", "2024-05-17").replace("OWN_JUDGEMENT", "COMPARABLE_LISTINGS")),
        422,
        "listings_required");
  }

  private String cymbal() throws Exception {
    return id(
        send(post("/api/cymbals"), "{'details':{'modelId':'" + model + "'},'sellingPrice':2000}"));
  }

  private void buy(String cymbalId, String details) throws Exception {
    id(
        send(
            post("/api/cymbals/" + cymbalId + "/acquisitions"),
            "{'source':'EBAY'," + details + "}"));
  }

  private String value(String cymbalId, int amount, String currency, String day) throws Exception {
    return id(
        send(post("/api/cymbals/" + cymbalId + "/valuations"), estimate(amount, currency, day)));
  }

  private static String estimate(int amount, String currency, String day) {
    return "{'amount':%d,'currency':'%s','valuedOn':'%s','method':'OWN_JUDGEMENT','confidence':'LOW'}"
        .formatted(amount, currency, day);
  }

  private void report(String currency) throws Exception {
    send(put("/api/currencies/reporting"), "{'currency':'" + currency + "'}")
        .andExpect(status().is2xxSuccessful());
  }

  private ResultActions of(String cymbalId) throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbalId + "/valuations"));
  }

  private ResultActions summary() throws Exception {
    return mvc.perform(get("/api/valuations/summary"));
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
    return JsonPath.read(
        result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
        "$.id");
  }
}
