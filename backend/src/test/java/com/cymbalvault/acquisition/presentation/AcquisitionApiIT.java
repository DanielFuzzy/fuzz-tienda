package com.cymbalvault.acquisition.presentation;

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
import com.cymbalvault.acquisition.api.AcquisitionRecorded;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class AcquisitionApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;
  @Autowired OutboxWorker worker;
  @Autowired RateServiceStub rates;

  private String model;
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate media.asset cascade");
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
  void keepsTheOriginalAmountAndConvertsAtTheRateOfThatDay() throws Exception {
    // 2024-05-19 was a Sunday.
    buy(cymbal, "'currency':'USD','price':100,'shipping':20.5,'acquiredOn':'2024-05-19'");
    of(cymbal)
        .andExpect(jsonPath("$[0].total.amount").value(120.5))
        .andExpect(jsonPath("$[0].reporting.state").value("NONE"));
    assertThat(events.stream(AcquisitionRecorded.class)).hasSize(1);

    report("EUR");
    of(cymbal).andExpect(jsonPath("$[0].reporting.state").value("WAITING"));
    worker.drain();
    of(cymbal)
        .andExpect(jsonPath("$[0].total.amount").value(120.5))
        .andExpect(jsonPath("$[0].total.currency").value("USD"))
        .andExpect(jsonPath("$[0].reporting.state").value("CONVERTED"))
        // 120.50 / 1.0844
        .andExpect(jsonPath("$[0].reporting.amount.amount").value(111.12))
        .andExpect(jsonPath("$[0].reporting.rate").value(0.9221689414))
        .andExpect(jsonPath("$[0].reporting.rateDate").value("2024-05-17"))
        .andExpect(
            jsonPath("$[0].reporting.rateSource").value("European Central Bank, via Frankfurter"));
  }

  @Test
  void aPurchaseIsFollowedUntilTheOwnerSaysItIsHere() throws Exception {
    buy(cymbal, "'price':null");
    String purchase = JsonPath.read(body(of(cymbal)), "$[0].id");
    String way = "/api/acquisitions/" + purchase + "/delivery";
    of(cymbal).andExpect(jsonPath("$[0].delivery").isEmpty());
    send(put(way + "/arrival"), "{'arrivedOn':'2026-01-02'}").andExpect(status().isNotFound());

    send(put(way), "{'shipped':false,'expectedBy':'2026-01-07','trackingNumber':'1Z 999'}")
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/deliveries"))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].cymbal.id").value(cymbal))
        .andExpect(jsonPath("$[0].delivery.status").value("SHIPPED"))
        .andExpect(jsonPath("$[0].delivery.expectedBy").value("2026-01-07"));
    send(put(way + "/arrival"), "{'arrivedOn':'2999-01-02'}")
        .andExpect(jsonPath("$.code").value("arrival_in_future"));
    send(put(way + "/arrival"), "{'arrivedOn':'2026-01-02'}").andExpect(status().isNoContent());
    mvc.perform(get("/api/deliveries")).andExpect(jsonPath("$.length()").value(0));
    of(cymbal).andExpect(jsonPath("$[0].delivery.arrivedOn").value("2026-01-02"));

    mvc.perform(delete(way + "/arrival").with(csrfCookie())).andExpect(status().isNoContent());
    of(cymbal).andExpect(jsonPath("$[0].delivery.status").value("SHIPPED"));
    mvc.perform(delete(way).with(csrfCookie())).andExpect(status().isNoContent());
    of(cymbal).andExpect(jsonPath("$[0].delivery").isEmpty());
  }

  @Test
  void changingTheReportingCurrencyKeepsEarlierConversionsAndOriginals() throws Exception {
    buy(cymbal, "'currency':'USD','price':100,'acquiredOn':'2024-05-17'");
    report("EUR");
    worker.drain();
    report("JPY");
    worker.drain();
    of(cymbal)
        .andExpect(jsonPath("$[0].total.currency").value("USD"))
        // Through the euro: 168.87 / 1.0844
        .andExpect(jsonPath("$[0].reporting.amount.amount").value(15573));
    int asked = rates.requests.size();
    report("EUR");
    of(cymbal).andExpect(jsonPath("$[0].reporting.amount.amount").value(92.22));
    worker.drain();
    assertThat(rates.requests).as("known rates are not fetched again").hasSize(asked);

    report("USD");
    of(cymbal)
        .andExpect(jsonPath("$[0].reporting.state").value("ORIGINAL"))
        .andExpect(jsonPath("$[0].reporting.amount.amount").value(100));
  }

  @Test
  void correctionMakesTheConversionWaitForANewOne() throws Exception {
    report("EUR");
    String id = buy(cymbal, "'currency':'USD','price':100,'acquiredOn':'2024-05-17'");
    worker.drain();
    String corrected =
        "{'version':0,'details':{'source':'EBAY','currency':'USD','price':200,'acquiredOn':'2024-05-17'}}";
    send(put("/api/acquisitions/" + id), corrected).andExpect(status().isNoContent());
    of(cymbal).andExpect(jsonPath("$[0].reporting.state").value("WAITING"));
    worker.drain();
    of(cymbal).andExpect(jsonPath("$[0].reporting.amount.amount").value(184.43));
    assertCode(send(put("/api/acquisitions/" + id), corrected), 409, "stale_version");
  }

  @Test
  void widerSourceCoversMoreCurrenciesAndTheOwnerCoversTheRest() throws Exception {
    report("EUR");
    buy(cymbal, "'currency':'ARS','price':96400,'acquiredOn':'2024-05-19'");
    String old = cymbal();
    String marks = buy(old, "'currency':'DEM','price':300,'acquiredOn':'1994-03-01'");
    worker.drain();
    of(cymbal)
        .andExpect(jsonPath("$[0].reporting.amount.amount").value(100))
        .andExpect(
            jsonPath("$[0].reporting.rateSource")
                .value("Average of several central banks, via Frankfurter"));
    of(old)
        .andExpect(jsonPath("$[0].reporting.state").value("UNAVAILABLE"))
        .andExpect(
            jsonPath("$[0].reporting.problem")
                .value("No rate from DEM to EUR is published for that day"));

    String byHand = "/api/acquisitions/" + marks + "/conversion";
    assertCode(send(put(byHand), "{'target':'EUR','rate':0}"), 422, "rate_invalid");
    assertCode(send(put(byHand), "{'target':'USD','rate':1}"), 409, "reporting_currency_changed");
    send(put(byHand), "{'target':'EUR','rate':0.511292}").andExpect(status().isNoContent());
    // Neither a retry nor a round trip through another currency replaces the owner's rate.
    send(post(byHand + "/retry"), "").andExpect(status().isNoContent());
    report("USD");
    report("EUR");
    worker.drain();
    of(old)
        .andExpect(jsonPath("$[0].reporting.amount.amount").value(153.39))
        .andExpect(jsonPath("$[0].reporting.rateSource").value("Entered by hand"));
  }

  @Test
  void unreachableServiceIsRetriedAndThenReported() throws Exception {
    report("EUR");
    rates.down = true;
    String id = buy(cymbal, "'currency':'USD','price':100,'acquiredOn':'2024-05-17'");
    for (int attempt = 0; attempt < 5; attempt++) {
      of(cymbal).andExpect(jsonPath("$[0].reporting.state").value("WAITING"));
      jdbc.update("update messaging.outbox set available_at = now() - interval '1 second'");
      worker.drain();
    }
    of(cymbal)
        .andExpect(jsonPath("$[0].reporting.state").value("UNAVAILABLE"))
        .andExpect(
            jsonPath("$[0].reporting.problem")
                .value("The exchange rate service could not be reached"));
    rates.down = false;
    send(post("/api/acquisitions/" + id + "/conversion/retry"), "");
    worker.drain();
    of(cymbal).andExpect(jsonPath("$[0].reporting.state").value("CONVERTED"));
  }

  @Test
  void summarySeparatesTheCollectionFromEverythingEverSpent() throws Exception {
    report("EUR");
    String sold = cymbal();
    String gift = cymbal();
    String unknown = cymbal();
    cymbal();
    buy(cymbal, "'currency':'EUR','price':50,'acquiredOn':'2023-01-01'");
    buy(sold, "'currency':'USD','price':100,'acquiredOn':'2024-05-17'");
    buy(gift, "'currency':'EUR','price':0");
    buy(unknown, "'currency':'DEM','price':10,'acquiredOn':'1990-01-01'");
    worker.drain();
    send(post("/api/cymbals/" + sold + "/archive"), "{'reason':'SOLD'}");

    mvc.perform(get("/api/acquisitions/summary"))
        .andExpect(jsonPath("$.reportingCurrency").value("EUR"))
        .andExpect(jsonPath("$.collectionCost").value(50))
        .andExpect(jsonPath("$.costKnown").value(2))
        .andExpect(jsonPath("$.cymbals").value(4))
        .andExpect(jsonPath("$.incomplete").value(1))
        .andExpect(jsonPath("$.notRecorded.length()").value(1))
        .andExpect(jsonPath("$.spentByYear[0].year").value(2024))
        .andExpect(jsonPath("$.spentByYear[0].amount").value(92.22))
        .andExpect(jsonPath("$.spentByYear[2].year").doesNotExist())
        .andExpect(
            jsonPath("$.spentByCurrency[?(@.total.currency=='USD')].total.amount").value(100.0));
    mvc.perform(get("/api/acquisitions")).andExpect(jsonPath("$.length()").value(4));
  }

  @Test
  void refusesWhatMakesNoSense() throws Exception {
    String path = "/api/cymbals/" + cymbal + "/acquisitions";
    assertCode(send(post(path), "{'source':'EBAY','price':5}"), 422, "currency_required");
    assertCode(
        send(post(path), "{'source':'EBAY','price':5.5,'currency':'JPY'}"),
        422,
        "amount_too_precise");
    assertCode(
        send(post(path), "{'source':'EBAY','listingUrl':'javascript:alert(1)'}"),
        422,
        "listing_url_invalid");
    assertCode(
        send(post(path), "{'source':'EBAY','acquiredOn':'2999-01-01'}"), 400, "validation_failed");
    assertCode(
        send(put("/api/currencies/reporting"), "{'currency':'XXX'}"), 422, "currency_unknown");
    assertCode(
        send(post("/api/listings/preview"), "{'url':'http://169.254.169.254/latest/meta-data'}"),
        422,
        "listing_address_refused");
    String id = buy(cymbal, "'currency':'EUR','price':5");
    send(post("/api/cymbals/" + cymbal + "/archive"), "{'reason':'SOLD'}");
    assertCode(send(delete("/api/acquisitions/" + id), ""), 422, "cymbal_archived");
  }

  @Test
  void evidenceBelongsToTheAcquisitionAndNotToTheGallery() throws Exception {
    String id = buy(cymbal, "'currency':'EUR','price':5");
    byte[] pdf = "%PDF-1.7 a receipt from the shop".getBytes(StandardCharsets.US_ASCII);
    evidence(id, "receipt.pdf", "application/pdf", pdf);
    evidence(
        id,
        "listing.png",
        "image/png",
        new ClassPathResource("media/plain.png").getContentAsByteArray());
    worker.drain();

    String list = body(mvc.perform(get("/api/acquisitions/" + id + "/evidence")));
    assertThat(JsonPath.<String>read(list, "$[0].status")).isEqualTo("READY");
    assertThat(fetch(JsonPath.read(list, "$[0].links.original"))).isEqualTo(pdf);
    assertThat(JsonPath.<String>read(list, "$[1].links.thumbnail"))
        .contains("/acquisitions/" + id + "/evidence/");
    mvc.perform(get("/api/cymbals/" + cymbal + "/media")).andExpect(jsonPath("$").isEmpty());
    mvc.perform(get("/api/media/covers?cymbalIds=" + cymbal)).andExpect(jsonPath("$").isEmpty());

    assertCode(
        send(
            post("/api/cymbals/" + cymbal + "/media"),
            "{'kind':'PHOTO','fileName':'a.pdf','contentType':'application/pdf','sizeBytes':9}"),
        422,
        "media_type_unsupported");
    assertCode(
        send(
            post("/api/cymbals/" + cymbal + "/media"),
            "{'kind':'EVIDENCE','fileName':'a.pdf','contentType':'application/pdf','sizeBytes':9}"),
        422,
        "evidence_needs_acquisition");
    send(delete("/api/acquisitions/" + id), "").andExpect(status().isNoContent());
    assertCode(
        send(
            post("/api/acquisitions/" + id + "/evidence"),
            "{'fileName':'a.pdf','contentType':'application/pdf','sizeBytes':9}"),
        404,
        "acquisition_not_found");
  }

  private void evidence(String acquisition, String name, String type, byte[] content)
      throws Exception {
    String permission =
        body(
            send(
                    post("/api/acquisitions/" + acquisition + "/evidence"),
                    "{'fileName':'%s','contentType':'%s','sizeBytes':%d}"
                        .formatted(name, type, content.length))
                .andExpect(status().isCreated()));
    try (HttpClient browser = HttpClient.newHttpClient()) {
      browser.send(
          HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
              .header("Content-Type", type)
              .PUT(BodyPublishers.ofByteArray(content))
              .build(),
          BodyHandlers.discarding());
    }
    send(post("/api/media/" + JsonPath.read(permission, "$.id") + "/completion"), "")
        .andExpect(status().isNoContent());
  }

  private static byte[] fetch(String url) throws Exception {
    try (HttpClient browser = HttpClient.newHttpClient()) {
      return browser
          .send(HttpRequest.newBuilder(URI.create(url)).build(), BodyHandlers.ofByteArray())
          .body();
    }
  }

  private String cymbal() throws Exception {
    return id(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
  }

  private String buy(String cymbalId, String details) throws Exception {
    return id(
        send(
            post("/api/cymbals/" + cymbalId + "/acquisitions"),
            "{'source':'EBAY'," + details + "}"));
  }

  private void report(String currency) throws Exception {
    send(put("/api/currencies/reporting"), "{'currency':'" + currency + "'}")
        .andExpect(status().isNoContent());
  }

  private ResultActions of(String cymbalId) throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbalId + "/acquisitions"));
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
