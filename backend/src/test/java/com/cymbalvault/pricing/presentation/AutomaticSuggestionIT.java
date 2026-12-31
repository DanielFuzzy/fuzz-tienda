package com.cymbalvault.pricing.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.IntegrationTest;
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
class AutomaticSuggestionIT {

  @Autowired MockMvc mvc;
  @Autowired AiServiceStub ai;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;

  private String model;

  @BeforeEach
  void setUp() throws Exception {
    ai.reset();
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

  @Test
  void aNewCymbalGetsAPriceThatWaitsForTheOwner() throws Exception {
    String first = register();
    worker.drain();
    // Nothing is known yet, and that is said instead of a made-up price.
    waiting()
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].suggestion.price").doesNotExist())
        .andExpect(jsonPath("$[0].suggestion.reasons[0]").value("TOO_LITTLE_EVIDENCE"));

    enter(first, "2000");
    enter(first, "2200");
    String second = register();
    worker.drain();
    String mexico = "$[?(@.cymbalId=='" + second + "' && @.currency=='MXN')].suggestion";
    waiting()
        .andExpect(jsonPath(mexico + ".price").value(2100.0))
        .andExpect(jsonPath(mexico + ".confidence").value("LOW"));
    // No listing was made and nothing was decided.
    assertThat(jdbc.queryForObject("select count(*) from sales.listing", Long.class)).isZero();
    assertThat(jdbc.queryForObject("select count(*) from pricing.decision", Long.class)).isZero();
  }

  @Test
  void itFollowsWhatBecomesKnownUntilTheOwnerDecides() throws Exception {
    String cymbal = register();
    enter(cymbal, "2000");
    enter(cymbal, "2200");
    worker.drain();
    assertThat(made(cymbal, "MEXICO")).isEqualTo(1);

    buy(cymbal);
    worker.drain();
    // The cost is known now.
    assertThat(made(cymbal, "MEXICO")).isEqualTo(2);

    jdbc.update(
        "insert into messaging.outbox (id, topic, subject_id, created_at, available_at)"
            + " values (gen_random_uuid(), 'pricing.suggest', ?::uuid, now(), now())",
        cymbal);
    worker.drain();
    assertThat(made(cymbal, "MEXICO")).as("nothing new to say").isEqualTo(2);

    List<String> found = JsonPath.read(body(waiting()), "$[?(@.currency=='MXN')].suggestion.id");
    String mexico = found.getFirst();
    send(post("/api/price-suggestions/" + mexico + "/decision"), "{'kind':'CHANGED','price':2300}")
        .andExpect(status().isNoContent());
    long elsewhere = made(cymbal, "UNITED_STATES");
    assess(cymbal);
    worker.drain();
    // Only the market that wasn't decided gets another one.
    assertThat(made(cymbal, "MEXICO")).isEqualTo(2);
    assertThat(made(cymbal, "UNITED_STATES")).isEqualTo(elsewhere + 1);
    waiting()
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].currency").value("USD"));
  }

  @Test
  void visitorsSeeNoneOfIt() throws Exception {
    mvc.perform(get("/api/price-suggestions/waiting").with(anonymous()))
        .andExpect(status().isUnauthorized());
  }

  private long made(String cymbal, String market) {
    return jdbc.queryForObject(
        "select count(*) from pricing.suggestion where cymbal_id = ?::uuid and market = ?",
        Long.class,
        cymbal,
        market);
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

  private void buy(String cymbal) throws Exception {
    send(
            post("/api/cymbals/" + cymbal + "/acquisitions"),
            "{'source':'ONLINE_RETAILER','acquiredOn':'2026-01-02','currency':'MXN','price':900}")
        .andExpect(status().isCreated());
  }

  private void assess(String cymbal) throws Exception {
    send(
            post("/api/cymbals/" + cymbal + "/condition-assessments"),
            "{'grade':'GOOD','assessedOn':'2026-02-03','defects':[]}")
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
