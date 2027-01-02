package com.cymbalvault.pricing.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.collection.api.CymbalRegistration;
import com.cymbalvault.collection.api.CymbalRegistration.Damage;
import com.cymbalvault.collection.api.CymbalRegistration.FirstAssessment;
import com.cymbalvault.collection.api.CymbalRegistration.NewCymbal;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The price of a cymbal before it is registered. */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class DraftPriceIT {

  private static final String CRASH =
      "'manufacturer':'Paiste','productLine':'2002','modelName':'Crash','type':'CRASH','diameterInches':18";
  private static final String GOOD_CRASH = CRASH + ",'grade':'GOOD','defects':0";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired AiServiceStub ai;
  @Autowired CymbalRegistration registration;

  @BeforeEach
  void setUp() {
    ai.reset();
    jdbc.execute("truncate pricing.market_search, pricing.draft");
    jdbc.execute(
        "truncate pricing.expense, pricing.market_rules, pricing.comparable, pricing.past_sale");
    jdbc.execute("truncate pricing.suggestion cascade");
    jdbc.execute("truncate aiingestion.batch, aiingestion.session cascade");
    jdbc.execute("truncate sales.listing, sales.sale cascade");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
  }

  @Test
  void theSearchStartsWithWhatWasReadFromThePhotos() throws Exception {
    offers(2000, 2200, 2400);
    String draft = analyzed(finding("DIAMETER_INCHES", "18"), finding("CONDITION_GRADE", "GOOD"));
    assertThat(ai.priceSearches).hasSize(1);
    assertThat(ai.priceSearches.getFirst())
        .contains("Paiste 2002 Crash, 18 inches, crash", "second-hand market in Mexico");

    describe(draft, GOOD_CRASH)
        .andExpect(jsonPath("$.currency").value("MXN"))
        .andExpect(jsonPath("$.suggestion.price").value(2200))
        .andExpect(jsonPath("$.suggestion.lowest").value(2000))
        .andExpect(jsonPath("$.suggestion.highest").value(2400))
        .andExpect(jsonPath("$.suggestion.confidence").value("LOW"))
        .andExpect(jsonPath("$.suggestion.evidence.length()").value(3))
        .andExpect(jsonPath("$.suggestion.evidence[0].kind").value("ASKED"))
        .andExpect(jsonPath("$.suggestion.evidence[0].url").value("https://shop.mx/list"))
        .andExpect(jsonPath("$.suggestion.evidence[0].place").value("Puebla"))
        .andExpect(jsonPath("$.suggestion.inputs.grade").value("GOOD"))
        .andExpect(jsonPath("$.research.searching").value(false))
        .andExpect(jsonPath("$.research.found").value(3))
        .andExpect(jsonPath("$.decision").doesNotExist())
        // Nobody knows what it cost, so nobody knows the profit.
        .andExpect(jsonPath("$.profit").doesNotExist());
    worker.drain();
    assertThat(ai.priceSearches).as("nothing new to search for").hasSize(1);
    assertThat(count("collection.manufacturer")).as("a price registers nothing").isZero();
  }

  @Test
  void lookingAgainShowsThePriceAndStartsNoSearch() throws Exception {
    offers(2000, 2200, 2400);
    String nobody = "/api/draft-prices/" + UUID.randomUUID();
    mvc.perform(get(nobody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cymbal").doesNotExist())
        .andExpect(jsonPath("$.price").doesNotExist());

    String draft = draft(GOOD_CRASH);
    jdbc.update(
        "update pricing.market_search set requested_at = now() - interval '1 year', finished_at = now() - interval '1 year'");
    mvc.perform(get("/api/draft-prices/" + draft))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cymbal.productLine").value("2002"))
        .andExpect(jsonPath("$.cymbal.grade").value("GOOD"))
        .andExpect(jsonPath("$.price.suggestion.price").value(2200))
        .andExpect(jsonPath("$.price.research.searching").value(false));
    worker.drain();
    assertThat(ai.priceSearches).hasSize(1);
    mvc.perform(get("/api/draft-prices/" + draft).with(anonymous()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void aNoteOfTheOwnerCorrectsOnlyWhatItIsAbout() throws Exception {
    ai.answer =
        "{'manufacturer':'','productLine':'K Custom','modelName':'','type':'UNKNOWN','diameterInches':0,'condition':'UNKNOWN','defects':1}"
            .replace('\'', '"');
    String notes = "/api/draft-prices/" + UUID.randomUUID() + "/notes";
    send(post(notes), "{" + CRASH + ",'note':'Es un K Custom y tiene una grieta'}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.manufacturer").value("Paiste"))
        .andExpect(jsonPath("$.productLine").value("K Custom"))
        .andExpect(jsonPath("$.modelName").value("Crash"))
        .andExpect(jsonPath("$.type").value("CRASH"))
        .andExpect(jsonPath("$.diameterInches").value(18))
        .andExpect(jsonPath("$.grade").doesNotExist())
        .andExpect(jsonPath("$.defects").value(1));
    assertThat(ai.requests.getLast()).contains("tiene una grieta", "Series: 2002");
    assertThat(ai.priceSearches).as("nothing is searched for yet").isEmpty();
    assertThat(count("pricing.draft")).isZero();

    send(post(notes), "{'note':' '}").andExpect(status().isBadRequest());
    ai.status = 500;
    send(post(notes), "{'note':'Es un ride'}").andExpect(status().isUnprocessableContent());
  }

  @Test
  void withoutUsedOnesTheNewPriceGivesOne() throws Exception {
    ai.pages = List.of("https://shop.mx/list");
    ai.newPrices =
        "{'prices':[{'title':'Nuevo','url':'https://shop.mx/list','price':5000,'currency':'MXN','used':false,'condition':'UNKNOWN','sameModel':true,'offered':'','place':''}]}"
            .replace('\'', '"');
    String draft = draft(GOOD_CRASH);
    assertThat(ai.newPriceSearches).hasSize(1);
    describe(draft, GOOD_CRASH)
        .andExpect(jsonPath("$.suggestion.price").value(3500))
        .andExpect(jsonPath("$.suggestion.reasons[0]").value("PART_OF_NEW_PRICE"))
        .andExpect(jsonPath("$.suggestion.evidence[0].use").value("PART_OF_NEW"));
    worker.drain();
    assertThat(ai.newPriceSearches).as("one search is enough").hasSize(1);

    // The part is the owner's to set.
    send(put("/api/pricing/markets/MEXICO"), "{'usedPercent':60}")
        .andExpect(status().isNoContent());
    describe(draft, GOOD_CRASH).andExpect(jsonPath("$.suggestion.price").value(3000));
  }

  @Test
  void searchesFromBeforeNewOnesCountedAreRepeated() throws Exception {
    offers(2000, 2200, 2400);
    String draft = draft(GOOD_CRASH);
    jdbc.update("update pricing.market_search set new_ones_too = false");
    describe(draft, GOOD_CRASH).andExpect(jsonPath("$.research.searching").value(true));
    worker.drain();
    describe(draft, GOOD_CRASH).andExpect(jsonPath("$.research.searching").value(false));
    assertThat(ai.priceSearches).hasSize(2);
    assertThat(ai.newPriceSearches).as("there are enough used ones").isEmpty();
  }

  @Test
  void asALastResortSalesOfRelatedCymbalsGiveOne() throws Exception {
    model();
    String other = related("Paiste", "Alpha", 17);
    related("Paiste", "Far too big", 22);
    String stranger = related("Meinl", "HCS", 18);
    pastSale(stranger, 700);
    String draft = draft(GOOD_CRASH);
    describe(draft, GOOD_CRASH)
        .andExpect(jsonPath("$.suggestion.price").value(700))
        .andExpect(jsonPath("$.suggestion.reasons[0]").value("FROM_RELATED_SALES"));
    // The same maker comes first.
    pastSale(other, 1300);
    describe(draft, GOOD_CRASH).andExpect(jsonPath("$.suggestion.price").value(1300));
  }

  private String related(String maker, String line, int inches) {
    jdbc.update(
        "insert into collection.manufacturer (id, name, version) values (gen_random_uuid(), ?, 0) on conflict do nothing",
        maker);
    return jdbc.queryForObject(
        "insert into collection.cymbal_model (id, manufacturer_id, product_line, name, type, diameter_inches, version)"
            + " select gen_random_uuid(), id, ?, 'Crash', 'CRASH', ?, 0 from collection.manufacturer where name = ? returning id::text",
        String.class,
        line,
        inches,
        maker);
  }

  private void pastSale(String model, int price) {
    jdbc.update(
        "insert into pricing.past_sale (id, model_id, title, source_row, market, sold_on, price, recorded_at)"
            + " values (gen_random_uuid(), ?::uuid, 'Sold before', ?, 'MEXICO', '2021-01-02', ?, now())",
        model,
        "Row " + price,
        price);
  }

  @Test
  void anIncompleteModelWaitsForTheOwner() throws Exception {
    offers(2000, 2200, 2400);
    String draft = analyzed();
    assertThat(ai.priceSearches).isEmpty();
    assertCode(register(draft, null), "price_missing");

    describe(draft, CRASH).andExpect(jsonPath("$.research.searching").value(true));
    worker.drain();
    describe(draft, CRASH).andExpect(jsonPath("$.suggestion.price").value(2200));
  }

  @Test
  void aSuggestionIsNoApproval() throws Exception {
    offers(2000, 2200, 2400);
    String draft = draft(GOOD_CRASH);
    assertCode(register(draft, "GOOD"), "price_missing");
    decide(draft, GOOD_CRASH, null).andExpect(jsonPath("$.decision.kind").value("REJECTED"));
    assertCode(register(draft, "GOOD"), "price_missing");

    decide(draft, GOOD_CRASH, "2200").andExpect(jsonPath("$.decision.kind").value("ACCEPTED"));
    decide(draft, GOOD_CRASH, "2350")
        .andExpect(jsonPath("$.decision.kind").value("CHANGED"))
        .andExpect(jsonPath("$.decision.approved").value(2350))
        .andExpect(jsonPath("$.suggestion.price").value(2200));
    UUID cymbal = registration.register(crash("GOOD"), UUID.fromString(draft));
    // What was suggested and what was approved both go along with the cymbal.
    mvc.perform(get("/api/cymbals/" + cymbal + "/price-suggestions"))
        .andExpect(jsonPath("$[0].suggestions[0].suggestion.price").value(2200))
        .andExpect(jsonPath("$[0].suggestions[0].decision.approved").value(2350));
    worker.drain();
    mvc.perform(get("/api/price-suggestions/waiting"))
        .andExpect(jsonPath("$[?(@.currency=='MXN')]").isEmpty());
    assertThat(count("sales.listing")).as("nothing is published").isZero();
  }

  @Test
  void aSearchNeverReplacesAnApprovedPriceUnlessAsked() throws Exception {
    String draft = UUID.randomUUID().toString();
    offers(2000, 2200, 2400);
    describe(draft, GOOD_CRASH).andExpect(jsonPath("$.suggestion.price").doesNotExist());
    decide(draft, GOOD_CRASH, "1500").andExpect(jsonPath("$.decision.kind").value("CHANGED"));
    worker.drain();
    describe(draft, GOOD_CRASH)
        .andExpect(jsonPath("$.decision.approved").value(1500))
        .andExpect(jsonPath("$.research.found").value(3));

    offers(3000, 3200, 3400);
    send(post("/api/draft-prices/" + draft + "/searches"), "").andExpect(status().isAccepted());
    worker.drain();
    describe(draft, GOOD_CRASH)
        .andExpect(jsonPath("$.suggestion.price").value(3200))
        .andExpect(jsonPath("$.decision").doesNotExist())
        .andExpect(jsonPath("$.approvedBefore").value(1500));
    assertThat(ai.priceSearches).hasSize(2);
  }

  @Test
  void anotherConditionOrModelNeedsAnotherApproval() throws Exception {
    offers(2000, 2200, 2400);
    String draft = draft(GOOD_CRASH);
    decide(draft, GOOD_CRASH, "2200");
    // What it cost changes nothing about its value.
    describe(draft, GOOD_CRASH + ",'paid':{'currency':'MXN','price':500}")
        .andExpect(jsonPath("$.decision.approved").value(2200));
    assertCode(register(draft, "POOR"), "price_outdated");

    String poor = CRASH + ",'grade':'POOR','defects':1";
    describe(draft, poor)
        .andExpect(jsonPath("$.suggestion.inputs.grade").value("POOR"))
        .andExpect(jsonPath("$.decision").doesNotExist())
        .andExpect(jsonPath("$.approvedBefore").value(2200));
    worker.drain();
    assertThat(ai.priceSearches).as("the same model").hasSize(1);
    assertCode(register(draft, "POOR"), "price_missing");

    describe(draft, GOOD_CRASH.replace("18", "20"))
        .andExpect(jsonPath("$.research.searching").value(true))
        .andExpect(jsonPath("$.suggestion.evidence.length()").value(0));
  }

  @Test
  void theProfitFollowsTheCost() throws Exception {
    offers(1900, 2000, 2100);
    String draft = draft(GOOD_CRASH);
    String paid =
        GOOD_CRASH
            + ",'paid':{'currency':'MXN','price':1400,'shipping':100,'feesAndTaxes':0,'acquiredOn':'2026-01-02'}";
    describe(draft, paid)
        .andExpect(jsonPath("$.cost.total.amount").value(1500))
        .andExpect(jsonPath("$.profit.gross").value(500))
        .andExpect(jsonPath("$.profit.marginPercent").value(closeTo(25, 0.01)))
        .andExpect(jsonPath("$.profit.markupPercent").value(closeTo(33.3, 0.05)));
    mvc.perform(get("/api/draft-prices/" + draft + "/profit?price=3000"))
        .andExpect(jsonPath("$.profit.gross").value(1500))
        .andExpect(jsonPath("$.profit.marginPercent").value(closeTo(50, 0.01)));
  }

  @Test
  void aFailedSearchLeavesThePriceToTheOwner() throws Exception {
    ai.searchStatus = 401;
    String draft = draft(GOOD_CRASH);
    describe(draft, GOOD_CRASH)
        .andExpect(jsonPath("$.research.failed").value(true))
        .andExpect(jsonPath("$.suggestion.price").doesNotExist())
        .andExpect(jsonPath("$.suggestion.reasons[0]").value("TOO_LITTLE_EVIDENCE"));
    send(
            post("/api/draft-prices/" + draft + "/decision"),
            "{'cymbal':{" + GOOD_CRASH + "},'price':0}")
        .andExpect(status().isUnprocessableContent());
    decide(draft, GOOD_CRASH, "1800");
    assertThat(register(draft, "GOOD")).isNull();
  }

  @Test
  void everyDraftKeepsItsOwnPrice() throws Exception {
    offers(2000, 2200, 2400);
    String first = draft(GOOD_CRASH);
    ai.searchStatus = 401;
    String second = draft(GOOD_CRASH.replace("'Crash'", "'Ride'"));
    // One of the same model shares the search, but not the approval.
    String twin = draft(CRASH + ",'grade':'FAIR','defects':0");
    assertThat(ai.priceSearches).hasSize(2);
    decide(first, GOOD_CRASH, "2200");
    describe(second, GOOD_CRASH.replace("'Crash'", "'Ride'"))
        .andExpect(jsonPath("$.suggestion.price").doesNotExist())
        .andExpect(jsonPath("$.research.failed").value(true))
        .andExpect(jsonPath("$.decision").doesNotExist());
    describe(twin, CRASH + ",'grade':'FAIR','defects':0")
        .andExpect(jsonPath("$.suggestion.evidence.length()").value(3))
        .andExpect(jsonPath("$.suggestion.inputs.grade").value("FAIR"))
        .andExpect(jsonPath("$.decision").doesNotExist());
    assertCode(register(twin, "FAIR"), "price_missing");
    assertThat(register(first, "GOOD")).isNull();
  }

  @Test
  void onlyTheOwnerSeesIt() throws Exception {
    mvc.perform(get("/api/draft-prices/" + UUID.randomUUID() + "/profit?price=1").with(anonymous()))
        .andExpect(status().isUnauthorized());
    send(put("/api/draft-prices/" + UUID.randomUUID()), "{'productLine':'2002'}")
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/draft-prices/" + UUID.randomUUID() + "/profit?price=1"))
        .andExpect(status().isNotFound());
  }

  private void offers(int... prices) {
    ai.pages = List.of("https://shop.mx/list");
    ai.prices =
        "{\"prices\":["
            + String.join(
                ",",
                IntStream.of(prices)
                    .mapToObj(price ->
                        "{\"title\":\"Crash %d\",\"url\":\"https://shop.mx/list\",\"price\":%d,\"currency\":\"MXN\",\"used\":true,\"condition\":\"UNKNOWN\",\"sameModel\":true,\"offered\":\"Paiste 2002 Crash 18\",\"place\":\"Puebla\"}"
                            .formatted(price + ai.priceSearches.size(), price))
                    .toList())
            + "]}";
  }

  private static String finding(String field, String value) {
    return "{\"field\":\"%s\",\"value\":\"%s\",\"confidence\":\"HIGH\",\"file\":0,\"evidence\":\"Text\"}"
        .formatted(field, value);
  }

  /** The model without its diameter, and what is given. */
  private String analyzed(String... findings) throws Exception {
    String common =
        String.join(
            ",",
            finding("MANUFACTURER", "Paiste"),
            finding("PRODUCT_LINE", "2002"),
            finding("MODEL_NAME", "Crash"),
            finding("TYPE", "CRASH"));
    ai.answer =
        "{\"findings\":["
            + common
            + (findings.length == 0 ? "" : "," + String.join(",", findings))
            + "],\"mainPhoto\":0}";
    String draft =
        JsonPath.read(
            body(send(post("/api/ingestions"), "").andExpect(status().isCreated())), "$.id");
    send(post("/api/ingestions/" + draft + "/analysis"), "{'text':'For sale'}")
        .andExpect(status().isAccepted());
    worker.drain();
    return draft;
  }

  /** Searched for. */
  private String draft(String cymbal) throws Exception {
    String draft = UUID.randomUUID().toString();
    describe(draft, cymbal);
    worker.drain();
    return draft;
  }

  private ResultActions describe(String draft, String cymbal) throws Exception {
    return send(put("/api/draft-prices/" + draft), "{" + cymbal + "}").andExpect(status().isOk());
  }

  private ResultActions decide(String draft, String cymbal, String price) throws Exception {
    return send(
            post("/api/draft-prices/" + draft + "/decision"),
            "{'cymbal':{" + cymbal + "},'price':" + price + "}")
        .andExpect(status().isOk());
  }

  /** The problem, or null if it was registered. */
  private Throwable register(String draft, String grade) throws Exception {
    NewCymbal cymbal = crash(grade);
    try {
      registration.register(cymbal, UUID.fromString(draft));
      return null;
    } catch (RuntimeException problem) {
      assertThat(count("collection.cymbal_asset")).isZero();
      return problem;
    }
  }

  private static void assertCode(Throwable problem, String code) {
    assertThat(problem).isNotNull().extracting("code").isEqualTo(code);
  }

  private NewCymbal crash(String grade) throws Exception {
    List<String> known =
        jdbc.queryForList("select id::text from collection.cymbal_model", String.class);
    String model = known.isEmpty() ? model() : known.getFirst();
    return new NewCymbal(
        UUID.fromString(model),
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        grade == null
            ? null
            : new FirstAssessment(
                LocalDate.of(2026, 1, 2),
                grade,
                grade.equals("POOR") ? List.of(new Damage("CRACK", null)) : List.of(),
                null));
  }

  private String model() throws Exception {
    String brand =
        JsonPath.read(body(send(post("/api/manufacturers"), "{'name':'Paiste'}")), "$.id");
    return JsonPath.read(
        body(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'2002','name':'Crash','type':'CRASH','diameterInches':18}"
                    .formatted(brand))),
        "$.id");
  }

  private int count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Integer.class);
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
