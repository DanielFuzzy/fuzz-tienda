package com.cymbalvault.aiingestion.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser
class BatchApiIT {

  private static final int[] SIZES = {20, 20, 18, 18, 14, 14, 10};

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired AiServiceStub ai;

  private String brand;
  private String batch;

  @BeforeEach
  void setUp() throws Exception {
    jdbc.execute("truncate aiingestion.batch, aiingestion.session cascade");
    jdbc.execute("truncate storage.placement_plan cascade");
    jdbc.execute("truncate storage.placement, storage.movement");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    ai.reset();
    brand = read(send(post("/api/manufacturers"), "{'name':'Paiste'}"), "$.id");
    batch = read(send(post("/api/batches"), ""), "$.id");
  }

  @Test
  void sevenCymbalsAreRegisteredTogetherAndPutAwayLater() throws Exception {
    List<String> drafts = sorted(7);
    List<String> models = new ArrayList<>();
    for (int i = 0; i < 7; i++) {
      models.add(model(SIZES[i]));
    }
    for (int i = 0; i < 7; i++) {
      // The third has a price without a currency, which nobody accepts.
      sheet(
              drafts.get(i),
              models.get(i),
              900 + 100 * i,
              i == 2 ? "{'source':'OTHER','price':9}" : "null")
          .andExpect(status().isNoContent());
      plan().andExpect(jsonPath("$.status").value(i < 6 ? "DRAFT" : "READY"));
    }
    ResultActions planned = plan().andExpect(jsonPath("$.cymbals", hasSize(7)));
    Map<String, String> places = places(planned);
    assertThat(places.values()).doesNotHaveDuplicates().doesNotContainNull();
    planned
        .andExpect(jsonPath("$.drawers[0].confirmed.cymbals").value(0))
        .andExpect(jsonPath("$.cymbals[0].reasons[0]").value(containsString("20″")));
    // Nothing of it is anywhere else yet.
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
    assertThat(stored()).isZero();

    ResultActions registered = register(drafts);
    registered.andExpect(jsonPath("$[2].cymbalId").doesNotExist());
    registered.andExpect(jsonPath("$[2].problem").value("Choose the currency of the amounts"));
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(6));
    assertThat(places(plan())).isEqualTo(places);
    assertThat(stored()).as("planned is not stored").isZero();

    // Corrected and sent again, together with the ones that are done.
    sheet(drafts.get(2), models.get(2), 1100, "null").andExpect(status().isNoContent());
    ResultActions again = register(drafts);
    again.andExpect(jsonPath("$[?(@.problem != null)]", hasSize(0)));
    for (int i : new int[] {0, 1, 3, 4, 5, 6}) {
      assertThat(read(again, "$[" + i + "].cymbalId"))
          .isEqualTo(read(registered, "$[" + i + "].cymbalId"));
    }
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(7));
    batch().andExpect(jsonPath("$.status").value("FINISHED"));
    plan().andExpect(jsonPath("$.status").value("AWAITING_PHYSICAL_PLACEMENT"));
    assertThat(places(plan())).isEqualTo(places);
    mvc.perform(get("/api/storage/plans"))
        .andExpect(jsonPath("$[0].id").value(batch))
        .andExpect(jsonPath("$[0].waiting").value(7));

    // One, then the rest. Only then do they count.
    putAway(drafts.subList(3, 4)).andExpect(jsonPath("$[?(@.problem != null)]", hasSize(0)));
    assertThat(stored()).isEqualTo(1);
    plan().andExpect(jsonPath("$.status").value("PARTIALLY_CONFIRMED"));
    // Repeating it changes nothing.
    putAway(drafts.subList(3, 4)).andExpect(jsonPath("$[?(@.problem != null)]", hasSize(0)));
    assertThat(stored()).isEqualTo(1);
    List<String> rest = new ArrayList<>(drafts);
    rest.remove(3);
    putAway(rest).andExpect(jsonPath("$[?(@.problem != null)]", hasSize(0)));
    assertThat(stored()).isEqualTo(7);
    plan().andExpect(jsonPath("$.status").value("COMPLETED"));
    mvc.perform(get("/api/storage/plans")).andExpect(jsonPath("$", hasSize(0)));
    List<Integer> weights =
        JsonPath.read(
            body(mvc.perform(get("/api/storage/drawers"))), "$.drawers[*].load.measuredGrams");
    assertThat(weights.stream().mapToInt(each -> each).sum()).isEqualTo(8400);
  }

  @Test
  void suggestedGroupsAreCheckedByTheOwner() throws Exception {
    List<String> photos = List.of(photo("a.png"), photo("b.png"), photo("c.png"));
    assertCode(send(post(path("/grouping")), ""), 409, "files_not_ready");
    worker.drain();
    ai.answer =
        """
        {"groups":[{"files":[1,2,9],"confidence":"HIGH","evidence":"Same stain"},
          {"files":[2],"confidence":"LOW","evidence":"Used before"}]}
        """;
    send(post(path("/grouping")), "").andExpect(status().isAccepted());
    assertCode(send(put(path("/groups")), "{'groups':[]}"), 409, "grouping_running");
    worker.drain();
    ResultActions suggested =
        batch()
            .andExpect(jsonPath("$.status").value("COLLECTING"))
            .andExpect(jsonPath("$.groupedBy").value("OpenAI"))
            .andExpect(jsonPath("$.groups", hasSize(1)))
            .andExpect(jsonPath("$.groups[0].photos", hasSize(2)))
            .andExpect(jsonPath("$.groups[0].evidence").value("Same stain"));
    String first = read(suggested, "$.groups[0].id");
    mvc.perform(get("/api/ingestions")).andExpect(jsonPath("$.drafts", hasSize(0)));

    // The third photo belongs to nobody yet.
    String half = group(first, photos.get(0), photos.get(1));
    assertCode(confirmGroups(half, false), 422, "photos_left");
    assertCode(
        confirmGroups(half + "," + group(UUID.randomUUID().toString(), photos.get(1)), false),
        422,
        "photo_used_twice");

    String second = UUID.randomUUID().toString();
    ai.answer =
        """
        {"findings":[{"field":"MANUFACTURER","value":"Zildjian","confidence":"HIGH","file":1,
          "evidence":"Logo"}]}
        """;
    confirmGroups(
            group(first, photos.get(0)) + "," + group(second, photos.get(1), photos.get(2)), true)
        .andExpect(status().isNoContent());
    worker.drain();
    batch()
        .andExpect(jsonPath("$.status").value("SORTED"))
        .andExpect(jsonPath("$.drafts[0].status").value("ANALYZED"))
        .andExpect(jsonPath("$.drafts[0].name").value("Zildjian"))
        .andExpect(jsonPath("$.drafts[1].id").value(second));
    mvc.perform(get("/api/ingestions/" + second + "/files"))
        .andExpect(jsonPath("$[*].id", hasItem(photos.get(2))))
        .andExpect(jsonPath("$", hasSize(2)));
    // Each cymbal is shown with a picture of its own.
    mvc.perform(get("/api/ingestions/covers?ids=" + first + "," + second))
        .andExpect(jsonPath("$[*].intakeId", containsInAnyOrder(first, second)))
        .andExpect(jsonPath("$[0].thumbnail").isNotEmpty())
        .andExpect(jsonPath("$[1].thumbnail").isNotEmpty());
    // They belong to the batch, so they are not listed a second time.
    mvc.perform(get("/api/ingestions")).andExpect(jsonPath("$.drafts", hasSize(0)));
    mvc.perform(get("/api/batches")).andExpect(jsonPath("$[0].cymbals").value(2));
    assertCode(confirmGroups(half, false), 409, "batch_sorted");
  }

  @Test
  void aSheetThatChangedIsNotRegistered() throws Exception {
    List<String> drafts = sorted(2);
    String model = model(18);
    sheet(drafts.get(0), model, 1500, "null").andExpect(status().isNoContent());
    send(put("/api/ingestions/" + drafts.get(0) + "/form"), "{'form':'something else'}")
        .andExpect(status().is2xxSuccessful());
    batch().andExpect(jsonPath("$.drafts[0].changedSince").value(true));
    register(drafts)
        .andExpect(jsonPath("$[0].problem").value(containsString("Check it again")))
        .andExpect(jsonPath("$[1].problem").value("Check this cymbal first"));
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
  }

  @Test
  void weightCanFollowAndThePlaceCanBeChosen() throws Exception {
    List<String> drafts = sorted(2);
    String model = model(18);
    sheet(drafts.get(0), model, null, "null").andExpect(status().isNoContent());
    sheet(drafts.get(1), model, 1500, "null").andExpect(status().isNoContent());
    ResultActions unweighed =
        plan()
            .andExpect(jsonPath("$.cymbals[0].weightGrams").doesNotExist())
            .andExpect(jsonPath("$.cymbals[0].warnings[0]").value(containsString("unknown")))
            .andExpect(jsonPath("$.warnings[0]").value(containsString("not counted as zero")));
    sheet(drafts.get(0), model, 1600, "null").andExpect(status().isNoContent());
    plan()
        .andExpect(jsonPath("$.cymbals[0].warnings", hasSize(0)))
        .andExpect(
            jsonPath("$.warnings[0]")
                .value("The limit of drawer 1 is approximate and not verified."));

    String drawer = read(unweighed, "$.drawers[1].drawerId");
    String place = "/api/storage/plans/" + batch + "/cymbals/" + drafts.get(0) + "/place";
    send(put(place), "{'drawerId':'%s','compartment':5}".formatted(drawer))
        .andExpect(status().isNoContent());
    plan()
        .andExpect(jsonPath("$.cymbals[0].place.compartment").value(5))
        .andExpect(jsonPath("$.cymbals[0].chosenByOwner").value(true));
    send(delete(place), "").andExpect(status().isNoContent());
    plan().andExpect(jsonPath("$.cymbals[0].chosenByOwner").value(false));
  }

  @Test
  void whatIsOnItsWayGetsNoPlaceYet() throws Exception {
    List<String> drafts = sorted(2);
    String model = model(18);
    String ordered =
        "{'source':'OTHER','delivery':{'shipped':true,'expectedFrom':'2099-01-02','expectedBy':'2099-01-05'}}";
    sheet(drafts.get(0), model, 1500, ordered).andExpect(status().isNoContent());
    sheet(drafts.get(1), model, 1500, "null").andExpect(status().isNoContent());
    batch().andExpect(jsonPath("$.drafts[0].sheet.onItsWay").value(true));
    plan()
        .andExpect(jsonPath("$.cymbals", hasSize(1)))
        .andExpect(jsonPath("$.cymbals[0].key").value(drafts.get(1)));
  }

  @Test
  void discardingKeepsWhatIsRegistered() throws Exception {
    List<String> drafts = sorted(3);
    String model = model(18);
    sheet(drafts.get(0), model, 1500, "null").andExpect(status().isNoContent());
    sheet(drafts.get(1), model, 1500, "null").andExpect(status().isNoContent());
    register(drafts.subList(0, 1)).andExpect(jsonPath("$[0].problem").doesNotExist());
    send(delete(path("/drafts/" + drafts.get(2))), "").andExpect(status().isNoContent());
    batch().andExpect(jsonPath("$.status").value("SORTED"));

    send(delete(path("")), "").andExpect(status().isNoContent());
    mvc.perform(get("/api/batches")).andExpect(jsonPath("$", hasSize(0)));
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(1));
    plan()
        .andExpect(jsonPath("$.status").value("AWAITING_PHYSICAL_PLACEMENT"))
        .andExpect(jsonPath("$.cymbals", hasSize(1)));
  }

  /** One photo and one draft for each. */
  private List<String> sorted(int count) throws Exception {
    List<String> drafts = new ArrayList<>();
    List<String> groups = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      String id = UUID.randomUUID().toString();
      drafts.add(id);
      groups.add(group(id, photo(i + ".png")));
    }
    worker.drain();
    confirmGroups(String.join(",", groups), false).andExpect(status().isNoContent());
    return drafts;
  }

  private String photo(String name) throws Exception {
    byte[] content = new ClassPathResource("media/plain.png").getContentAsByteArray();
    String permission =
        body(
            send(
                    post(path("/files")),
                    "{'fileName':'%s','contentType':'image/png','sizeBytes':%d}"
                        .formatted(name, content.length))
                .andExpect(status().isCreated()));
    try (HttpClient browser = HttpClient.newHttpClient()) {
      browser.send(
          HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
              .header("Content-Type", "image/png")
              .PUT(BodyPublishers.ofByteArray(content))
              .build(),
          BodyHandlers.discarding());
    }
    String id = JsonPath.read(permission, "$.id");
    send(post("/api/media/" + id + "/completion"), "").andExpect(status().isNoContent());
    return id;
  }

  private static String group(String id, String... photos) {
    return "{'id':'%s','photos':[%s]}"
        .formatted(
            id,
            List.of(photos).stream()
                .map(each -> "'" + each + "'")
                .collect(Collectors.joining(",")));
  }

  private ResultActions confirmGroups(String groups, boolean scan) throws Exception {
    return send(
        post(path("/groups/confirmation")), "{'groups':[%s],'scan':%s}".formatted(groups, scan));
  }

  private String model(int inches) throws Exception {
    return read(
        send(
            post("/api/cymbal-models"),
            "{'manufacturerId':'%s','productLine':'2002','name':'%s','type':'CRASH','diameterInches':%d}"
                .formatted(brand, UUID.randomUUID(), inches)),
        "$.id");
  }

  private ResultActions sheet(String draft, String model, Integer grams, String acquisition)
      throws Exception {
    String weight = grams == null ? "" : ",'weightGrams':" + grams + ",'weightSource':'MEASURED'";
    return send(
        put(path("/drafts/" + draft + "/sheet")),
        "{'form':'%s %s','confirmation':{'details':{'modelId':'%s'%s},'acquisition':%s,'decisions':[]}}"
            .formatted(model, grams, model, weight, acquisition));
  }

  private ResultActions register(List<String> drafts) throws Exception {
    return send(post(path("/registrations")), "{'drafts':" + list(drafts) + "}")
        .andExpect(status().isOk());
  }

  private ResultActions putAway(List<String> keys) throws Exception {
    return send(
            post("/api/storage/plans/" + batch + "/placements"), "{'cymbals':" + list(keys) + "}")
        .andExpect(status().isOk());
  }

  private static String list(List<String> ids) {
    return ids.stream().map(each -> "'" + each + "'").collect(Collectors.joining(",", "[", "]"));
  }

  private ResultActions batch() throws Exception {
    return mvc.perform(get(path(""))).andExpect(status().isOk());
  }

  private ResultActions plan() throws Exception {
    return mvc.perform(get("/api/storage/plans/" + batch)).andExpect(status().isOk());
  }

  private static Map<String, String> places(ResultActions plan) throws Exception {
    List<Map<String, Object>> cymbals = JsonPath.read(body(plan), "$.cymbals");
    return cymbals.stream()
        .collect(
            Collectors.toMap(
                each -> (String) each.get("key"),
                each -> {
                  Map<?, ?> place = (Map<?, ?>) each.get("place");
                  return place.get("drawerNumber") + " C" + place.get("compartment");
                }));
  }

  private int stored() {
    return jdbc.queryForObject("select count(*) from storage.placement", Integer.class);
  }

  private String path(String rest) {
    return "/api/batches/" + batch + rest;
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

  private static String read(ResultActions result, String path) throws Exception {
    return JsonPath.read(body(result.andExpect(status().is2xxSuccessful())), path);
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
