package com.cymbalvault.collection.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.collection.api.ConditionAssessed;
import com.cymbalvault.collection.api.CymbalArchived;
import com.cymbalvault.collection.api.CymbalRegistered;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class CollectionApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;

  private String paiste;
  private String crash18;

  @BeforeEach
  void startFromASmallCatalog() throws Exception {
    // Truncation bypasses the append-only row triggers.
    jdbc.execute("truncate collection.manufacturer cascade");
    paiste =
        createdId(send(post("/api/manufacturers"), "{'name':'Paiste','country':'Switzerland'}"));
    crash18 = createdId(send(post("/api/cymbal-models"), model(paiste, "2002", "Crash", "18")));
  }

  @Test
  void registersTwoCymbalsOfOneModelWithTheirOwnIdentity() throws Exception {
    String first = register(crash18, "'nickname':'Left'");
    String second = register(crash18, "'nickname':'Right'");

    assertThat(first).isNotEqualTo(second);
    mvc.perform(get("/api/cymbals/" + first))
        .andExpect(jsonPath("$.nickname").value("Left"))
        .andExpect(jsonPath("$.model.manufacturerName").value("Paiste"))
        .andExpect(jsonPath("$.model.diameterInches").value(18.0))
        .andExpect(jsonPath("$.model.cymbalCount").value(2))
        .andExpect(jsonPath("$.status").value("IN_COLLECTION"));
    assertThat(events.stream(CymbalRegistered.class)).hasSize(2);
  }

  @Test
  void noCymbalIsRegisteredWithoutASellingPrice() throws Exception {
    String request = "{'details':{'modelId':'%s'}%s}";
    send(post("/api/cymbals"), request.formatted(crash18, "")).andExpect(status().isBadRequest());
    assertCode(
        send(post("/api/cymbals"), request.formatted(crash18, ",'sellingPrice':0")),
        422,
        "price_zero");
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
  }

  @Test
  void registrationAndItsFirstAssessmentSucceedOrFailTogether() throws Exception {
    send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s'},'initialAssessment':{'assessedOn':'2999-01-01','grade':'GOOD'},'sellingPrice':2000}"
                .formatted(crash18))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("assessment_in_future"));

    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
    assertThat(events.stream(CymbalRegistered.class)).isEmpty();
  }

  @Test
  void conditionHistoryAccumulatesAndTheLatestObservationWins() throws Exception {
    String id = register(crash18, "'nickname':'x'");
    assess(id, "2026-05-01", "FAIR", "{'type':'CRACK','description':'edge'},{'type':'KEYHOLE'}");
    assess(id, "2020-01-01", "EXCELLENT", "");

    mvc.perform(get("/api/cymbals/" + id + "/condition-assessments"))
        .andExpect(jsonPath("$[*].grade").value(contains("FAIR", "EXCELLENT")))
        .andExpect(jsonPath("$[0].defects[*].type").value(contains("CRACK", "KEYHOLE")));
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.items[0].currentGrade").value("FAIR"));
    assertThat(events.stream(ConditionAssessed.class)).hasSize(2);
  }

  @Test
  void databaseRefusesToRewriteConditionHistory() throws Exception {
    String id = register(crash18, "'nickname':'x'");
    assess(id, "2026-05-01", "FAIR", "{'type':'CRACK'}");

    for (String sql :
        new String[] {
          "update collection.condition_assessment set grade = 'MINT'",
          "delete from collection.condition_defect"
        }) {
      assertThatThrownBy(() -> jdbc.execute(sql))
          .isInstanceOf(DataAccessException.class)
          .hasMessageContaining("append-only");
    }
  }

  @Test
  void updateNeedsTheCurrentVersion() throws Exception {
    String id = register(crash18, "'nickname':'Before'");
    String body = "{'version':%d,'details':{'modelId':'" + crash18 + "','nickname':'%s'}}";

    send(put("/api/cymbals/" + id), body.formatted(0, "After")).andExpect(status().isNoContent());
    send(put("/api/cymbals/" + id), body.formatted(0, "Lost update"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("stale_version"));

    mvc.perform(get("/api/cymbals/" + id))
        .andExpect(jsonPath("$.nickname").value("After"))
        .andExpect(jsonPath("$.version").value(1));
  }

  @Test
  void archivedCymbalLeavesTheCollectionButKeepsItsRecord() throws Exception {
    String id = register(crash18, "'nickname':'Sold one'");
    send(post("/api/cymbals/" + id + "/archive"), "{'reason':'SOLD'}")
        .andExpect(status().isNoContent());

    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
    mvc.perform(get("/api/cymbals?status=ARCHIVED")).andExpect(jsonPath("$.total").value(1));
    mvc.perform(get("/api/cymbals/" + id)).andExpect(jsonPath("$.archiveReason").value("SOLD"));
    mvc.perform(get("/api/collection/summary")).andExpect(jsonPath("$.cymbals").value(0));
    assertThat(events.stream(CymbalArchived.class)).hasSize(1);

    send(post("/api/cymbals/" + id + "/restore"), "{}").andExpect(status().isNoContent());
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(1));
  }

  @Test
  void searchCombinesWordsAndFilters() throws Exception {
    String ride = createdId(send(post("/api/cymbal-models"), model(paiste, "2002", "Ride", "22")));
    register(crash18, "'nickname':'Main 100%'");
    register(ride, "'nickname':'Wash'");

    assertFound("q=paiste 2002", 2);
    assertFound("q=2002 18", 1);
    assertFound("q=100%", 1);
    assertFound("q=_", 0);
    assertFound("minDiameter=20", 1);
    assertFound("maxDiameter=20&q=wash", 0);
    assertFound("type=CRASH&manufacturerId=" + paiste, 1);
    assertFound("grade=MINT", 0);
    mvc.perform(get("/api/cymbals?sort=DIAMETER&size=1&page=1"))
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].nickname").value("Main 100%"))
        .andExpect(jsonPath("$.total").value(2));
  }

  @Test
  void aWeightIsEstimatedFromWeighedCymbalsAndNeverReplacesAMeasurement() throws Exception {
    String unknown = register(crash18, "'nickname':'Unknown'");
    String guessed = register(crash18, "'weightGrams':900,'weightSource':'ESTIMATED'");
    String estimate = "/api/cymbals/" + unknown + "/weight-estimate";
    // An estimate is no evidence for the next one.
    mvc.perform(get(estimate))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.estimate.basis").value("CALCULATED"))
        .andExpect(jsonPath("$.estimate.confidence").value("LOW"));

    String weighed =
        register(crash18, "'nickname':'Left','weightGrams':1500,'weightSource':'MEASURED'");
    mvc.perform(get(estimate))
        .andExpect(jsonPath("$.measuredGrams").doesNotExist())
        .andExpect(jsonPath("$.estimate.basis").value("SAME_MODEL"))
        .andExpect(jsonPath("$.estimate.likely").value(1500))
        .andExpect(jsonPath("$.estimate.own", hasSize(1)))
        .andExpect(jsonPath("$.estimate.own[0].name").value("Paiste 2002 Crash (Left)"));
    // Looking stores nothing.
    mvc.perform(get("/api/cymbals/" + unknown)).andExpect(jsonPath("$.weightGrams").doesNotExist());

    send(post(estimate + "/adoption"), "{'weightGrams':1480}").andExpect(status().isNoContent());
    mvc.perform(get("/api/cymbals/" + unknown))
        .andExpect(jsonPath("$.weightGrams").value(1480))
        .andExpect(jsonPath("$.weightSource").value("ESTIMATED"));
    assertCode(send(post(estimate + "/adoption"), "{}"), 400, "validation_failed");

    // A weighed cymbal is not its own evidence, and keeps its weight.
    String own = "/api/cymbals/" + weighed + "/weight-estimate";
    mvc.perform(get(own))
        .andExpect(jsonPath("$.measuredGrams").value(1500))
        .andExpect(jsonPath("$.estimate.basis").value("CALCULATED"));
    assertCode(
        send(post(own + "/adoption"), "{'weightGrams':1000}"), 422, "weight_already_measured");
    mvc.perform(get("/api/cymbals/" + weighed)).andExpect(jsonPath("$.weightGrams").value(1500));
    assertThat(guessed).isNotNull();
  }

  @Test
  void summaryCountsActiveCymbals() throws Exception {
    String id = register(crash18, "'nickname':'a'");
    register(crash18, "'nickname':'b'");
    assess(id, "2026-05-01", "GOOD", "");

    mvc.perform(get("/api/collection/summary"))
        .andExpect(jsonPath("$.cymbals").value(2))
        .andExpect(jsonPath("$.manufacturers").value(1))
        .andExpect(jsonPath("$.withoutAssessment").value(1))
        .andExpect(jsonPath("$.byManufacturer[0].label").value("Paiste"))
        .andExpect(jsonPath("$.byType[0].count").value(2));
  }

  @Test
  void catalogRejectsDuplicatesAndProtectsEntriesInUse() throws Exception {
    register(crash18, "'nickname':'a'");

    assertCode(send(post("/api/manufacturers"), "{'name':'PAISTE'}"), 409, "manufacturer_exists");
    assertCode(
        send(post("/api/cymbal-models"), model(paiste, "2002", "crash", "18.0")),
        409,
        "model_exists");
    assertCode(send(delete("/api/cymbal-models/" + crash18), ""), 409, "model_in_use");
    assertCode(send(delete("/api/manufacturers/" + paiste), ""), 409, "manufacturer_in_use");
  }

  @Test
  void unusedCatalogEntriesCanBeEditedAndDeleted() throws Exception {
    send(put("/api/cymbal-models/" + crash18), model(paiste, "2002", "Medium", "19"))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/cymbal-models")).andExpect(jsonPath("$[0].name").value("Medium"));

    send(delete("/api/cymbal-models/" + crash18), "").andExpect(status().isNoContent());
    send(delete("/api/manufacturers/" + paiste), "").andExpect(status().isNoContent());
    mvc.perform(get("/api/manufacturers")).andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void invalidInputIsExplainedPerField() throws Exception {
    assertCode(send(post("/api/manufacturers"), "{'name':' '}"), 400, "validation_failed")
        .andExpect(jsonPath("$.errors[0].field").value("name"));
    mvc.perform(get("/api/cymbals?size=1000")).andExpect(status().isBadRequest());
    mvc.perform(get("/api/cymbals/not-a-uuid")).andExpect(status().isBadRequest());
    mvc.perform(get("/api/cymbals/00000000-0000-0000-0000-000000000000"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("cymbal_not_found"));
  }

  @Test
  void apiIsDocumented() throws Exception {
    mvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paths['/api/cymbals'].post").exists());
  }

  private void assertFound(String query, int total) throws Exception {
    MockHttpServletRequestBuilder request = get("/api/cymbals");
    for (String pair : query.split("&")) {
      String[] parts = pair.split("=", 2);
      request.param(parts[0], parts[1]);
    }
    mvc.perform(request).andExpect(jsonPath("$.total").value(total));
  }

  private static ResultActions assertCode(ResultActions result, int status, String code)
      throws Exception {
    return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
  }

  private String register(String modelId, String extra) throws Exception {
    return createdId(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s',%s},'sellingPrice':2000}".formatted(modelId, extra)));
  }

  private void assess(String id, String date, String grade, String defects) throws Exception {
    createdId(
        send(
            post("/api/cymbals/" + id + "/condition-assessments"),
            "{'assessedOn':'%s','grade':'%s','defects':[%s]}".formatted(date, grade, defects)));
  }

  private static String model(String manufacturer, String line, String name, String diameter) {
    return "{'manufacturerId':'%s','productLine':'%s','name':'%s','type':'%s','diameterInches':%s}"
        .formatted(manufacturer, line, name, name.equals("Ride") ? "RIDE" : "CRASH", diameter);
  }

  /** Single quotes stand for double quotes to keep the JSON readable. */
  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String createdId(ResultActions result) throws Exception {
    return JsonPath.read(
        result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
        "$.id");
  }
}
