package com.cymbalvault.storage.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class DrawerApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  private String brand;
  private String crash;
  private String hats;
  private String splash;

  @BeforeEach
  void emptyDrawersAndThreeCymbals() throws Exception {
    jdbc.execute("truncate storage.unit cascade");
    jdbc.execute("truncate storage.placement, storage.movement");
    jdbc.execute(
        "update storage.drawer set limit_grams = 300000, limit_verified = false, notes = null");
    jdbc.execute(
        "update storage.compartment set max_weight_grams = null, max_cymbals = null,"
            + " max_diameter_inches = null, notes = null");
    jdbc.execute("truncate collection.manufacturer cascade");
    brand = id(send(post("/api/manufacturers"), "{'name':'Paiste'}"));
    crash = cymbal("CRASH", 18, "'weightGrams':1500,'weightSource':'MEASURED'");
    hats = cymbal("HI_HAT", 14, "'weightGrams':900");
    splash = cymbal("SPLASH", 10, "'nickname':'Tiny'");
  }

  @Test
  void bothDrawersComeWithEightEmptyColumnsInOneAnswer() throws Exception {
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(jsonPath("$.drawers", hasSize(2)))
        .andExpect(jsonPath("$.drawers[*].number").value(contains(1, 2)))
        .andExpect(
            jsonPath("$.drawers[0].compartments[*].number").value(contains(1, 2, 3, 4, 5, 6, 7, 8)))
        .andExpect(jsonPath("$.drawers[1].compartments", hasSize(8)))
        .andExpect(jsonPath("$.drawers[0].limitGrams").value(300_000))
        .andExpect(jsonPath("$.drawers[0].limitVerified").value(false))
        .andExpect(jsonPath("$.drawers[0].level").value("EMPTY"))
        .andExpect(jsonPath("$.drawers[0].balance.state").value("EMPTY"))
        .andExpect(jsonPath("$.drawers[0].compartments[0].limits.maxWeightGrams").doesNotExist())
        .andExpect(jsonPath("$.collection").value(3))
        .andExpect(jsonPath("$.notStored", hasSize(3)));
  }

  @Test
  void theDrawersCanNeitherGrowNorShrink() {
    assertThatThrownBy(() -> jdbc.execute("delete from storage.compartment where number = 8"))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> jdbc.execute("delete from storage.drawer"))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() ->
            jdbc.execute(
                "insert into storage.compartment (id, drawer_id, number)"
                    + " select gen_random_uuid(), id, 9 from storage.drawer"))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() ->
            jdbc.execute(
                "insert into storage.drawer (id, number, limit_grams, limit_verified, version)"
                    + " values (gen_random_uuid(), 3, 1, false, 0)"))
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void adviceShowsTheLoadsAndChangesNothing() throws Exception {
    place(hats, 1, 1, 0).andExpect(status().isNoContent());
    String advice =
        body(
            mvc.perform(get("/api/cymbals/" + crash + "/drawer/recommendation"))
                .andExpect(jsonPath("$.options", hasSize(16)))
                .andExpect(jsonPath("$.options[0].drawerNumber").value(1))
                .andExpect(jsonPath("$.options[0].compartment").value(8))
                .andExpect(jsonPath("$.options[0].drawerBefore.measuredGrams").value(0))
                .andExpect(jsonPath("$.options[0].drawerAfter.measuredGrams").value(1500))
                .andExpect(jsonPath("$.options[0].drawerAfter.estimatedGrams").value(900))
                .andExpect(jsonPath("$.options[0].score.zone").value(0.0))
                .andExpect(
                    jsonPath("$.warnings")
                        .value(hasItem("The limit of drawer 1 is approximate and not verified."))));
    assertThat(JsonPath.<Integer>read(advice, "$.options[0].frontToBack")).isZero();
    mvc.perform(get("/api/cymbals/" + crash + "/drawer"))
        .andExpect(jsonPath("$.place").doesNotExist())
        .andExpect(jsonPath("$.movements", empty()));
  }

  @Test
  void storingTakingOutAndReturningIsRemembered() throws Exception {
    place(hats, 1, 3, 0).andExpect(status().isNoContent());
    place(splash, 1, 3, 0).andExpect(status().isNoContent());
    place(crash, 1, 3, 1).andExpect(status().isNoContent());

    // The splash is in front of the crash.
    mvc.perform(get("/api/cymbals/" + crash + "/drawer"))
        .andExpect(jsonPath("$.place.drawerNumber").value(1))
        .andExpect(jsonPath("$.place.compartment").value(3))
        .andExpect(jsonPath("$.place.frontToBack").value(1))
        .andExpect(jsonPath("$.place.inFront[*].id").value(contains(splash)));
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(
            jsonPath("$.drawers[0].compartments[2].cymbals[*].id")
                .value(contains(splash, crash, hats)))
        .andExpect(jsonPath("$.drawers[0].load.measuredGrams").value(1500))
        .andExpect(jsonPath("$.drawers[0].load.estimatedGrams").value(900))
        .andExpect(jsonPath("$.drawers[0].load.withUnknownWeight").value(1))
        .andExpect(jsonPath("$.notStored", empty()));

    send(post("/api/cymbals/" + crash + "/drawer/removal"), movement(1, "a gig"))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(jsonPath("$.drawers[0].load.measuredGrams").value(0))
        .andExpect(
            jsonPath("$.drawers[0].compartments[2].cymbals[*].id").value(contains(splash, hats)))
        .andExpect(jsonPath("$.takenOut[0].cymbal.id").value(crash))
        .andExpect(jsonPath("$.takenOut[0].compartment").value(3))
        .andExpect(jsonPath("$.takenOut[0].reason").value("a gig"));
    assertCode(
        send(post("/api/cymbals/" + crash + "/drawer/removal"), movement(1, null)),
        422,
        "cymbal_not_stored");

    send(post("/api/cymbals/" + crash + "/drawer/return"), movement(1, null))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(jsonPath("$.takenOut", empty()))
        .andExpect(
            jsonPath("$.drawers[0].compartments[2].cymbals[*].id")
                .value(contains(splash, crash, hats)));
    mvc.perform(get("/api/cymbals/" + crash + "/drawer"))
        .andExpect(
            jsonPath("$.movements[*].kind").value(contains("RETURNED", "TAKEN_OUT", "PLACED")))
        .andExpect(jsonPath("$.movements[1].from.unitName").value("Drawer 1"))
        .andExpect(jsonPath("$.movements[1].from.placeName").value("C3"));
    assertCode(
        send(post("/api/cymbals/" + crash + "/drawer/return"), movement(1, null)),
        422,
        "cymbal_not_taken_out");
    // Both stays are in the general history too.
    mvc.perform(get("/api/cymbals/" + crash + "/storage"))
        .andExpect(jsonPath("$.history[*].stackName").value(contains("C3", "C3")));
  }

  @Test
  void aCymbalMovesBetweenDrawersAndStacksButIsNeverInTwoPlaces() throws Exception {
    String unit =
        id(
            send(
                post("/api/storage/units"),
                "{'unit':{'name':'Bag','kind':'BAG'},'stacks':[{'name':'Main','maxCymbals':3}]}"));
    String units = body(mvc.perform(get("/api/storage/units")));
    String stack = JsonPath.read(units, "$[0].stacks[0].id");
    place(crash, 1, 1, 0);
    place(crash, 2, 8, 0).andExpect(status().isNoContent());

    send(
            post("/api/cymbals/" + crash + "/storage/moves"),
            "{'stackId':'%s','position':0,'unitVersion':0}".formatted(stack))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(jsonPath("$.load.cymbals").value(0))
        .andExpect(jsonPath("$.takenOut", empty()))
        .andExpect(jsonPath("$.notStored", hasSize(2)));
    place(crash, 1, 8, 0).andExpect(status().isNoContent());
    mvc.perform(get("/api/storage/units"))
        .andExpect(jsonPath("$[0].id").value(unit))
        .andExpect(jsonPath("$[0].stacks[0].cymbals", empty()));

    mvc.perform(get("/api/storage/movements"))
        .andExpect(jsonPath("$[*].kind").value(contains("MOVED", "MOVED", "MOVED", "PLACED")))
        .andExpect(jsonPath("$[0].from.unitName").value("Bag"))
        .andExpect(jsonPath("$[0].to.placeName").value("C8"))
        .andExpect(jsonPath("$[0].cymbal.id").value(crash));
    assertThat(openPlacements()).isEqualTo(1);
  }

  @Test
  void anOutdatedPictureIsRefused() throws Exception {
    long seen = version(1);
    place(crash, 1, 1, 0);
    assertCode(place(hats, 1, 1, 0, seen), 409, "stale_version");
    assertCode(
        send(
            post("/api/cymbals/" + crash + "/drawer/removal"),
            "{'drawerVersion':%d}".formatted(seen)),
        409,
        "stale_version");
  }

  @Test
  void twoSimultaneousMovesOfOneCymbalLeaveItInOnePlace() throws Exception {
    long[] versions = {version(1), version(2)};
    try (var pool = Executors.newFixedThreadPool(2)) {
      var results =
          pool.invokeAll(
              Stream.of(1, 2)
                  .<Callable<Integer>>map(drawer ->
                      () ->
                          mvc.perform(
                                  post("/api/cymbals/" + crash + "/drawer/placement")
                                      .with(csrfCookie())
                                      .with(user("owner").roles("ADMIN"))
                                      .contentType(MediaType.APPLICATION_JSON)
                                      .content(
                                          placement(drawer, 1, 0, versions[drawer - 1])
                                              .replace('\'', '"')))
                              .andReturn()
                              .getResponse()
                              .getStatus())
                  .toList());
      // Depending on timing the second one is refused, or runs later as an ordinary move.
      assertThat(results).extracting(result -> result.get()).contains(204).isSubsetOf(204, 409);
    }
    assertThat(openPlacements()).isEqualTo(1);
  }

  @Test
  void limitsAreSetByTheOwnerAndThenChecked() throws Exception {
    send(
            put("/api/storage/drawers/" + drawer(1) + "/compartments/3"),
            "{'version':%d,'maxCymbals':1}".formatted(version(1)))
        .andExpect(status().isNoContent());
    send(
            put("/api/storage/drawers/" + drawer(2)),
            "{'version':%d,'limitGrams':1000,'limitVerified':true,'notes':'Checked'}"
                .formatted(version(2)))
        .andExpect(status().isNoContent());
    place(hats, 1, 3, 0).andExpect(status().isNoContent());
    assertCode(place(splash, 1, 3, 0), 422, "compartment_full");
    assertCode(place(crash, 2, 1, 0), 422, "drawer_too_heavy");
    mvc.perform(get("/api/cymbals/" + crash + "/drawer/recommendation"))
        .andExpect(jsonPath("$.options", hasSize(7)))
        .andExpect(jsonPath("$.rejections", hasSize(9)))
        .andExpect(jsonPath("$.rejections[0].reason").value("This column is full"));
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(jsonPath("$.drawers[0].compartments[2].level").value("HIGH"))
        .andExpect(jsonPath("$.drawers[0].compartments[2].share").value(1.0))
        .andExpect(jsonPath("$.drawers[1].notes").value("Checked"));
    assertCode(
        send(
            put("/api/storage/drawers/" + drawer(1) + "/compartments/9"),
            "{'version':%d}".formatted(version(1))),
        404,
        "compartment_not_found");
  }

  @Test
  void aWeightCanBeMeasuredLater() throws Exception {
    place(hats, 1, 3, 0);
    mvc.perform(get("/api/cymbals/" + hats)).andExpect(jsonPath("$.weightSource").doesNotExist());
    send(put("/api/cymbals/" + hats + "/weight"), "{'weightGrams':912,'weightSource':'MEASURED'}")
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(jsonPath("$.load.measuredGrams").value(912))
        .andExpect(jsonPath("$.load.estimatedGrams").value(0));
    send(put("/api/cymbals/" + hats + "/weight"), "{'weightSource':'MEASURED'}")
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/cymbals/" + hats))
        .andExpect(jsonPath("$.weightGrams").doesNotExist())
        .andExpect(jsonPath("$.weightSource").doesNotExist());
  }

  @Test
  void archivingFreesThePlaceForGood() throws Exception {
    place(crash, 1, 1, 0);
    send(post("/api/cymbals/" + crash + "/archive"), "{'reason':'SOLD'}")
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/storage/drawers"))
        .andExpect(jsonPath("$.load.cymbals").value(0))
        .andExpect(jsonPath("$.takenOut", empty()));
    mvc.perform(get("/api/cymbals/" + crash + "/drawer"))
        .andExpect(jsonPath("$.movements[0].kind").value("LEFT_COLLECTION"));
    assertCode(place(crash, 1, 1, 0), 422, "cymbal_archived");
  }

  @Test
  void offersOneMoveOnlyWhenItIsWorthIt() throws Exception {
    place(crash, 1, 1, 0);
    mvc.perform(get("/api/storage/drawers/rebalance")).andExpect(status().isNoContent());
    place(crash, 1, 4, 0);
    mvc.perform(get("/api/storage/drawers/rebalance"))
        .andExpect(jsonPath("$.cymbal.id").value(crash))
        .andExpect(jsonPath("$.from.compartment").value(4))
        .andExpect(jsonPath("$.to.compartment").value(1));
  }

  private int openPlacements() {
    return jdbc.queryForObject(
        "select count(*) from storage.placement where ended_at is null", Integer.class);
  }

  private String cymbal(String type, int diameter, String more) throws Exception {
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'2002','name':'%s','type':'%s','diameterInches':%d}"
                    .formatted(brand, type, type, diameter)));
    return id(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'" + model + "'," + more + "},'sellingPrice':2000}"));
  }

  private ResultActions place(String cymbal, int drawer, int column, int index) throws Exception {
    return place(cymbal, drawer, column, index, version(drawer));
  }

  private ResultActions place(String cymbal, int drawer, int column, int index, long version)
      throws Exception {
    return send(
        post("/api/cymbals/" + cymbal + "/drawer/placement"),
        placement(drawer, column, index, version));
  }

  private String placement(int drawer, int column, int index, long version) {
    return "{'drawerId':'%s','compartment':%d,'frontToBack':%d,'drawerVersion':%d}"
        .formatted(drawer(drawer), column, index, version);
  }

  private String movement(int drawer, String reason) {
    String more = reason == null ? "" : ",'reason':'" + reason + "'";
    return "{'drawerVersion':" + version(drawer) + more + "}";
  }

  private String drawer(int number) {
    return jdbc.queryForObject(
        "select id::text from storage.drawer where number = ?", String.class, number);
  }

  private long version(int number) {
    return jdbc.queryForObject(
        "select version from storage.drawer where number = ?", Long.class, number);
  }

  /** Single quotes stand for double quotes to keep the JSON readable. */
  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static ResultActions assertCode(ResultActions result, int status, String code)
      throws Exception {
    return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
  }

  private static String id(ResultActions result) throws Exception {
    return JsonPath.read(body(result.andExpect(status().isCreated())), "$.id");
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
