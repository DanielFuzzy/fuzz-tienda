package com.cymbalvault.pricing.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.ApprovedPrice;
import com.cymbalvault.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
class SuggestionApiIT {

  @Autowired MockMvc mvc;
  @Autowired AiServiceStub ai;
  @Autowired JdbcTemplate jdbc;

  private String cymbal;
  private String twin;

  @BeforeEach
  void setUp() throws Exception {
    ai.reset();
    jdbc.execute("truncate pricing.expense, pricing.market_rules, pricing.comparable");
    jdbc.execute("truncate pricing.suggestion cascade");
    jdbc.execute("truncate valuation.estimate cascade");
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
    twin =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
    ApprovedPrice.forget(jdbc);
  }

  @Test
  void aPriceIsSuggestedFromTheEvidenceOfItsMarketOnly() throws Exception {
    suggest("MEXICO");
    all()
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.price").doesNotExist())
        .andExpect(
            jsonPath("$[0].suggestions[0].suggestion.reasons[0]").value("TOO_LITTLE_EVIDENCE"));

    // Another one of the model was sold. A sale in dollars says nothing about Mexico.
    send(
            post("/api/cymbals/" + twin + "/sales"),
            "{'soldOn':'%s','price':1000,'currency':'MXN'}".formatted(yesterday()))
        .andExpect(status().isCreated());
    send(
            post("/api/cymbals/" + cymbal + "/sales"),
            "{'soldOn':'%s','price':90,'currency':'USD'}".formatted(yesterday()))
        .andExpect(status().isCreated());
    // Entered for the twin, so it counts for this one too.
    String entered = id(enter(twin, "MEXICO", "SOLD", "1400").andExpect(status().isCreated()));
    // Entered for a valuation before.
    send(
            post("/api/cymbals/" + cymbal + "/valuations"),
            "{'amount':1500,'currency':'MXN','valuedOn':'%1$s','method':'COMPARABLE_LISTINGS','confidence':'LOW','listings':[{'title':'Ride','kind':'ASKED','price':1500,'currency':'MXN','seenOn':'%1$s'}]}"
                .formatted(yesterday()))
        .andExpect(status().isCreated());

    String suggestion = suggest("MEXICO");
    all()
        .andExpect(jsonPath("$[0].suggestions.length()").value(2))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.id").value(suggestion))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.price").value(1200))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.lowest").value(1000))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.evidence.length()").value(3))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.inputs.sameModel").value(1))
        .andExpect(jsonPath("$[0].suggestions[0].decision").doesNotExist())
        .andExpect(jsonPath("$[0].prices[0].id").value(entered))
        .andExpect(jsonPath("$[1].prices").isEmpty())
        .andExpect(jsonPath("$[1].suggestions").isEmpty());
    suggest("UNITED_STATES");
    all()
        .andExpect(jsonPath("$[1].suggestions[0].suggestion.price").value(90))
        .andExpect(jsonPath("$[1].suggestions[0].suggestion.reasons[1]").value("FEW_PRICES"))
        .andExpect(jsonPath("$[1].suggestions[0].suggestion.evidence.length()").value(1));

    // What was suggested stays as it was, although the evidence is gone.
    send(delete("/api/market-prices/" + entered), "").andExpect(status().isNoContent());
    assertCode(send(delete("/api/market-prices/" + entered), ""), 404, "price_not_found");
    all()
        .andExpect(jsonPath("$[0].prices").isEmpty())
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.price").value(1200));
  }

  @Test
  void theOwnerDecidesOnceAndNoListingChanges() throws Exception {
    enter(cymbal, "MEXICO", "SOLD", "1000");
    enter(cymbal, "MEXICO", "SOLD", "1400");
    String listing = id(send(post("/api/cymbals/" + cymbal + "/listings"), ""));
    send(
            put("/api/listings/" + listing),
            "{'version':0,'title':'Ride','price':999,'currency':'MXN','photos':[]}")
        .andExpect(status().isNoContent());
    String first = suggest("MEXICO");
    assertCode(decide(first, "{'kind':'CHANGED'}"), 422, "price_zero");
    decide(first, "{'kind':'CHANGED','price':1250}").andExpect(status().isNoContent());
    assertCode(decide(first, "{'kind':'ACCEPTED'}"), 409, "already_decided");
    String second = suggest("MEXICO");
    decide(second, "{'kind':'REJECTED'}").andExpect(status().isNoContent());
    all()
        .andExpect(jsonPath("$[0].suggestions[0].decision.kind").value("REJECTED"))
        .andExpect(jsonPath("$[0].suggestions[0].decision.approved").doesNotExist())
        .andExpect(jsonPath("$[0].suggestions[1].decision.approved").value(1250))
        .andExpect(jsonPath("$[0].suggestions[1].suggestion.price").value(1200));
    mvc.perform(get("/api/listings/" + listing))
        .andExpect(jsonPath("$.listing.content.price.amount").value(999));
  }

  @Test
  void enteredPricesAreChecked() throws Exception {
    assertCode(enter(cymbal, "MEXICO", "SOLD", "0"), 422, "price_zero");
    assertCode(
        send(
            post("/api/cymbals/" + cymbal + "/market-prices"),
            "{'market':'MEXICO','kind':'SOLD','title':'x','price':5,'grade':'SHINY','seenOn':'%s'}"
                .formatted(yesterday())),
        422,
        "grade_unknown");
    mvc.perform(get("/api/cymbals/" + cymbal + "/price-suggestions").with(anonymous()))
        .andExpect(status().isUnauthorized());
  }

  private static LocalDate yesterday() {
    return LocalDate.now(ZoneOffset.UTC).minusDays(1);
  }

  private String suggest(String market) throws Exception {
    return id(
        send(post("/api/cymbals/" + cymbal + "/price-suggestions/" + market), "")
            .andExpect(status().isCreated()));
  }

  private ResultActions all() throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbal + "/price-suggestions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].currency").value("MXN"));
  }

  private ResultActions decide(String suggestion, String decision) throws Exception {
    return send(post("/api/price-suggestions/" + suggestion + "/decision"), decision);
  }

  private ResultActions enter(String cymbal, String market, String kind, String price)
      throws Exception {
    return send(
        post("/api/cymbals/" + cymbal + "/market-prices"),
        "{'market':'%s','kind':'%s','title':'Meinl HCS 20','price':%s,'grade':null,'seenOn':'%s'}"
            .formatted(market, kind, price, yesterday()));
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
