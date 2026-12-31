package com.cymbalvault.storage.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.storage.api.CymbalMoved;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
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
class StorageApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;

  private String brand;
  private String ride;
  private String crash;
  private String splash;
  private String unit;
  private String stack;

  @BeforeEach
  void setUpACaseAndThreeCymbals() throws Exception {
    jdbc.execute("truncate storage.unit cascade");
    jdbc.execute("truncate collection.manufacturer cascade");
    brand = id(send(post("/api/manufacturers"), "{'name':'Paiste'}"));
    ride = cymbal("RIDE", 22);
    crash = cymbal("CRASH", 18);
    splash = cymbal("SPLASH", 10);
    unit = createUnit("Case", 3);
    stack = stackOf(unit);
  }

  @Test
  void recommendationIsOnlyAdviceUntilTheMoveIsConfirmed() throws Exception {
    move(ride, stack, 0).andExpect(status().isNoContent());
    move(splash, stack, 1).andExpect(status().isNoContent());

    String advice = body(mvc.perform(get("/api/cymbals/" + crash + "/storage/recommendation")));
    assertThat(JsonPath.<Integer>read(advice, "$.suggestions[0].position")).isEqualTo(1);
    mvc.perform(get("/api/cymbals/" + crash + "/storage"))
        .andExpect(jsonPath("$.location").doesNotExist())
        .andExpect(jsonPath("$.history", empty()));

    move(crash, stack, 1).andExpect(status().isNoContent());
    mvc.perform(get("/api/storage/units"))
        .andExpect(jsonPath("$[0].stacks[0].cymbals[*].id").value(contains(ride, crash, splash)));
    mvc.perform(get("/api/cymbals/" + splash + "/storage"))
        .andExpect(jsonPath("$.location.position").value(2))
        .andExpect(jsonPath("$.location.stackSize").value(3));
    assertThat(events.stream(CymbalMoved.class)).hasSize(3);
  }

  @Test
  void historyKeepsEveryStayAcrossUnitsButNotEveryReorder() throws Exception {
    String bag = createUnit("Bag", 2);
    move(crash, stack, 0);
    move(splash, stack, 1);
    move(crash, stack, 1).andExpect(status().isNoContent());
    move(crash, stackOf(bag), 0).andExpect(status().isNoContent());
    send(post("/api/cymbals/" + crash + "/storage/removal"), "").andExpect(status().isNoContent());
    // The history survives the unit itself.
    send(delete("/api/storage/units/" + bag), "").andExpect(status().isNoContent());

    mvc.perform(get("/api/cymbals/" + crash + "/storage"))
        .andExpect(jsonPath("$.location").doesNotExist())
        .andExpect(jsonPath("$.history[*].unitName").value(contains("Bag", "Case")))
        .andExpect(jsonPath("$.history[0].endedAt").exists());
    mvc.perform(get("/api/cymbals/" + splash + "/storage"))
        .andExpect(jsonPath("$.location.position").value(0));
    assertCode(
        send(post("/api/cymbals/" + crash + "/storage/removal"), ""), 422, "cymbal_not_stored");
  }

  @Test
  void failedMoveLeavesTheCymbalWhereItWas() throws Exception {
    String bag = createUnit("Bag", 1);
    move(crash, stack, 0);
    move(splash, stackOf(bag), 0);

    assertCode(move(crash, stackOf(bag), 0), 422, "stack_full");
    mvc.perform(get("/api/cymbals/" + crash + "/storage"))
        .andExpect(jsonPath("$.location.unitName").value("Case"))
        .andExpect(jsonPath("$.history", hasSize(1)));
  }

  @Test
  void outdatedPictureOfTheUnitIsRefused() throws Exception {
    long seen = version(unit);
    move(ride, stack, 0);

    assertCode(move(crash, stack, 0, seen), 409, "stale_version");
  }

  @Test
  void archivingFreesThePlace() throws Exception {
    move(crash, stack, 0);
    send(post("/api/cymbals/" + crash + "/archive"), "{'reason':'SOLD'}")
        .andExpect(status().isNoContent());

    mvc.perform(get("/api/storage/units")).andExpect(jsonPath("$[0].stacks[0].cymbals", empty()));
    mvc.perform(get("/api/cymbals/" + crash + "/storage"))
        .andExpect(jsonPath("$.history", hasSize(1)));
    assertCode(move(crash, stack, 0), 422, "cymbal_archived");
    assertCode(
        mvc.perform(get("/api/cymbals/" + crash + "/storage/recommendation")),
        422,
        "cymbal_archived");
  }

  @Test
  void unitsAndStacksCanBeConfiguredButNotBelowTheirContents() throws Exception {
    move(ride, stack, 0);
    String path = "/api/storage/units/" + unit;
    String change = "{'version':%d,'stack':{'name':'Main','maxCymbals':3,'maxDiameterInches':%s}}";

    assertCode(
        send(put(path + "/stacks/" + stack), change.formatted(version(unit), "20")),
        422,
        "stack_contents_do_not_fit");
    send(put(path + "/stacks/" + stack), change.formatted(version(unit), "22.5"))
        .andExpect(status().isNoContent());
    assertCode(send(delete(path), ""), 409, "unit_not_empty");
    assertCode(send(delete(path + "/stacks/" + stack), ""), 409, "stack_not_empty");

    String hats =
        id(
            send(
                post(path + "/stacks"),
                "{'name':'Hats','maxCymbals':4,'allowedTypes':['HI_HAT','BELL']}"));
    assertCode(move(crash, hats, 0), 422, "cymbal_type_not_allowed");
    mvc.perform(get("/api/storage/units"))
        .andExpect(jsonPath("$[0].stacks[0].maxDiameterInches").value(22.5))
        .andExpect(jsonPath("$[0].stacks[1].allowedTypes").value(contains("BELL", "HI_HAT")));
    send(delete(path + "/stacks/" + hats), "").andExpect(status().isNoContent());

    assertCode(
        send(post(path + "/stacks"), "{'name':'X','maxCymbals':1,'allowedTypes':['TUBA']}"),
        422,
        "cymbal_type_unknown");
    assertCode(send(post("/api/storage/units"), unitJson("CASE", 1)), 409, "unit_exists");
  }

  @Test
  void summaryShowsUseAndWhatIsNotStored() throws Exception {
    move(ride, stack, 0);
    move(crash, stack, 1);

    mvc.perform(get("/api/storage/summary"))
        .andExpect(jsonPath("$.stored").value(2))
        .andExpect(jsonPath("$.capacity").value(3))
        .andExpect(jsonPath("$.notStored[*].id").value(contains(splash)))
        .andExpect(jsonPath("$.recentlyPlaced[*].cymbal.id").value(contains(crash, ride)));
  }

  @Test
  void simultaneousMovesOfOneCymbalLeaveItInOnePlace() throws Exception {
    String bag = createUnit("Bag", 3);
    String[] stacks = {stack, stackOf(bag)};
    long[] versions = {version(unit), version(bag)};
    try (var pool = Executors.newFixedThreadPool(2)) {
      var results =
          pool.invokeAll(
              Stream.of(0, 1)
                  .<Callable<Integer>>map(i ->
                      () ->
                          mvc.perform(
                                  post("/api/cymbals/" + crash + "/storage/moves")
                                      .with(csrfCookie())
                                      .with(user("owner").roles("ADMIN"))
                                      .contentType(MediaType.APPLICATION_JSON)
                                      .content(moveJson(stacks[i], 0, versions[i])))
                              .andReturn()
                              .getResponse()
                              .getStatus())
                  .toList());
      // Depending on timing the second one is refused, or runs later as an ordinary move.
      assertThat(results).extracting(result -> result.get()).contains(204).isSubsetOf(204, 409);
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from storage.placement where ended_at is null", Integer.class))
        .isEqualTo(1);
  }

  private String cymbal(String type, int diameter) throws Exception {
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'2002','name':'%s','type':'%s','diameterInches':%d}"
                    .formatted(brand, type, type, diameter)));
    return id(
        send(post("/api/cymbals"), "{'details':{'modelId':'" + model + "'},'sellingPrice':2000}"));
  }

  private String createUnit(String name, int capacity) throws Exception {
    return id(send(post("/api/storage/units"), unitJson(name, capacity)));
  }

  private static String unitJson(String name, int capacity) {
    return "{'unit':{'name':'%s','kind':'CASE'},'stacks':[{'name':'Main','maxCymbals':%d}]}"
        .formatted(name, capacity);
  }

  private String stackOf(String unitId) throws Exception {
    return JsonPath.<List<String>>read(units(), "$[?(@.id=='" + unitId + "')].stacks[0].id")
        .getFirst();
  }

  private long version(String unitId) throws Exception {
    return JsonPath.<List<Integer>>read(units(), "$[?(@.id=='" + unitId + "')].version").getFirst();
  }

  private String units() throws Exception {
    return body(mvc.perform(get("/api/storage/units")));
  }

  private ResultActions move(String cymbal, String stackId, int position) throws Exception {
    long version =
        JsonPath.<List<Integer>>read(units(), "$[?('" + stackId + "' in @.stacks[*].id)].version")
            .getFirst();
    return move(cymbal, stackId, position, version);
  }

  private ResultActions move(String cymbal, String stackId, int position, long version)
      throws Exception {
    return send(
        post("/api/cymbals/" + cymbal + "/storage/moves"), moveJson(stackId, position, version));
  }

  private static String moveJson(String stackId, int position, long version) {
    return "{\"stackId\":\"%s\",\"position\":%d,\"unitVersion\":%d}"
        .formatted(stackId, position, version);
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
