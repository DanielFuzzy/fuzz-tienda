package com.cymbalvault.aiingestion.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.ApprovedPrice;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.QrPictures;
import com.cymbalvault.identity.api.QrLabelAssigned;
import com.cymbalvault.identity.api.QrLabelRegistered;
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
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The sticker on the back is in the photos, so nobody has to scan it a second time. */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class LabelAtRegistrationIT {

  private static final String A = "FT-0123456789ABCDEF";
  private static final String B = "FT-FEDCBA9876543210";
  private static final String C = " odd one, with spaces ";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;
  @Autowired OutboxWorker worker;
  @Autowired AiServiceStub ai;

  private String batch;

  @BeforeEach
  void setUp() throws Exception {
    jdbc.execute("truncate identity.qr_label");
    jdbc.execute("truncate aiingestion.batch, aiingestion.session cascade");
    jdbc.execute("truncate storage.placement_plan cascade");
    jdbc.execute("truncate storage.placement, storage.movement");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    ai.reset();
    ai.answer =
        """
        {"findings":[
          {"field":"MANUFACTURER","value":"Paiste","confidence":"HIGH","file":1,"evidence":"Logo"},
          {"field":"PRODUCT_LINE","value":"2002","confidence":"HIGH","file":1,"evidence":"Print"},
          {"field":"MODEL_NAME","value":"Crash","confidence":"HIGH","file":1,"evidence":"Print"},
          {"field":"TYPE","value":"CRASH","confidence":"HIGH","file":1,"evidence":"Profile"},
          {"field":"DIAMETER_INCHES","value":"18","confidence":"HIGH","file":1,"evidence":"Ink"}
        ],"mainPhoto":1}
        """;
    batch = read(send(post("/api/batches"), ""), "$.id");
  }

  @Test
  void theLabelInThePhotoIsAssignedWithTheRegistration() throws Exception {
    String photo = photo(QrPictures.back(A));
    String draft = scanned().getFirst();
    labels(draft)
        .andExpect(jsonPath("$.searching").value(false))
        .andExpect(jsonPath("$.found", hasSize(1)))
        .andExpect(jsonPath("$.found[0].payload").value(A))
        .andExpect(jsonPath("$.found[0].status").value("NEW"))
        .andExpect(jsonPath("$.found[0].photos", contains(photo)))
        .andExpect(jsonPath("$.found[0].unsure").value(false));
    assertThat(count("identity.qr_label")).as("looking registers nothing").isZero();

    // It is never dropped just because nobody mentioned it.
    assertCode(approve(draft, "null"), 409, "label_undecided");
    assertThat(cymbals()).isZero();

    String cymbal = read(approve(draft, take(A)), "$.cymbalId");
    resolve(A)
        .andExpect(jsonPath("$.origin").value("PREPRINTED"))
        .andExpect(jsonPath("$.status").value("ASSIGNED"))
        .andExpect(jsonPath("$.cymbal.id").value(cymbal));
    assertThat(events.stream(QrLabelRegistered.class)).hasSize(1);
    assertThat(events.stream(QrLabelAssigned.class)).hasSize(1);

    assertThat(read(approve(draft, take(A)), "$.cymbalId")).isEqualTo(cymbal);
    assertThat(cymbals()).isEqualTo(1);
    assertThat(count("identity.qr_label")).isEqualTo(1);
  }

  @Test
  void everyCymbalOfAScanGetsItsOwnLabel() throws Exception {
    photo(QrPictures.back());
    photo(QrPictures.back(A));
    photo(QrPictures.back(A));
    photo(QrPictures.back(B));
    photo(QrPictures.back(C));
    photo(QrPictures.back());
    List<String> drafts = scanned("[1,2,3]", "[4]", "[5]", "[6]");
    labels(drafts.get(0))
        .andExpect(jsonPath("$.found", hasSize(1)))
        .andExpect(jsonPath("$.found[0].photos", hasSize(2)));
    // Registered in another order, so that nothing depends on it.
    String third = read(approve(drafts.get(2), take(C)), "$.cymbalId");
    String first = read(approve(drafts.get(0), take(A)), "$.cymbalId");
    String second = read(approve(drafts.get(1), take(B)), "$.cymbalId");
    labels(drafts.get(3)).andExpect(jsonPath("$.found", hasSize(0)));
    approve(drafts.get(3), "null").andExpect(status().isOk());
    resolve(A).andExpect(jsonPath("$.cymbal.id").value(first));
    resolve(B).andExpect(jsonPath("$.cymbal.id").value(second));
    resolve(C).andExpect(jsonPath("$.cymbal.id").value(third));
    assertThat(count("identity.qr_label")).isEqualTo(3);
  }

  @Test
  void severalLabelsOnOneCymbalAreForTheOwnerToTellApart() throws Exception {
    photo(QrPictures.back(A, B));
    String draft = scanned().getFirst();
    labels(draft).andExpect(jsonPath("$.found[*].payload", containsInAnyOrder(A, B)));
    assertCode(approve(draft, take(B)), 409, "label_unchecked");
    assertCode(approve(draft, "{'payload':'FT-other','checked':true}"), 409, "label_changed");
    assertThat(cymbals()).isZero();
    String cymbal = read(approve(draft, checked(B)), "$.cymbalId");
    resolve(B).andExpect(jsonPath("$.cymbal.id").value(cymbal));
    assertCode(resolve(A), 404, "unknown_code");
  }

  @Test
  void oneLabelInTwoCymbalsGoesToOneOfThem() throws Exception {
    photo(QrPictures.back(A));
    photo(QrPictures.back(A));
    List<String> drafts = scanned("[1]", "[2]");
    labels(drafts.get(0)).andExpect(jsonPath("$.found[0].alsoIn", contains(drafts.get(1))));
    labels(drafts.get(1)).andExpect(jsonPath("$.found[0].alsoIn", contains(drafts.get(0))));
    assertCode(approve(drafts.get(0), take(A)), 409, "label_unchecked");
    String cymbal = read(approve(drafts.get(0), checked(A)), "$.cymbalId");

    labels(drafts.get(1))
        .andExpect(jsonPath("$.found[0].status").value("ASSIGNED"))
        .andExpect(jsonPath("$.found[0].cymbalId").value(cymbal))
        .andExpect(jsonPath("$.found[0].cymbalName").value("Paiste 2002 Crash 18″"));
    assertCode(approve(drafts.get(1), checked(A)), 409, "label_already_assigned");
    assertThat(cymbals()).isEqualTo(1);
    approve(drafts.get(1), "{}").andExpect(status().isOk());
    resolve(A).andExpect(jsonPath("$.cymbal.id").value(cymbal));
  }

  @Test
  void whatIsKnownAboutALabelDecidesWhetherItCanBeUsed() throws Exception {
    String label = read(send(post("/api/qr-labels/preprinted"), "{'payload':'" + A + "'}"), "$.id");
    photo(QrPictures.back(A));
    String draft = scanned().getFirst();
    labels(draft).andExpect(jsonPath("$.found[0].status").value("AVAILABLE"));
    send(post("/api/qr-labels/" + label + "/lost"), "");
    labels(draft)
        .andExpect(jsonPath("$.found[0].status").value("LOST"))
        .andExpect(jsonPath("$.found[0].labelId").value(label));
    assertCode(approve(draft, checked(A)), 422, "label_not_available");
    send(post("/api/qr-labels/" + label + "/retire"), "");
    labels(draft).andExpect(jsonPath("$.found[0].status").value("RETIRED"));
    assertCode(approve(draft, checked(A)), 422, "label_not_available");
    assertThat(cymbals()).isZero();

    // The owner holds another one in front of the camera instead.
    look(draft, B)
        .andExpect(jsonPath("$.status").value("NEW"))
        .andExpect(jsonPath("$.photos", hasSize(0)));
    look(draft, "http://localhost:4200/q/0000000000000000")
        .andExpect(jsonPath("$.status").value("NOT_ISSUED"));
    String cymbal =
        read(approve(draft, "{'payload':'%s','scanned':true}".formatted(B)), "$.cymbalId");
    resolve(B).andExpect(jsonPath("$.cymbal.id").value(cymbal));
    resolve(A).andExpect(jsonPath("$.status").value("RETIRED"));
  }

  @Test
  void aFreeLabelOfTheVaultIsAssignedAsItIs() throws Exception {
    String payload = read(send(post("/api/qr-labels/generated"), "{'count':1}"), "$[0].payload");
    photo(QrPictures.back(payload));
    String cymbal = read(approve(scanned().getFirst(), take(payload)), "$.cymbalId");
    resolve(payload)
        .andExpect(jsonPath("$.origin").value("GENERATED"))
        .andExpect(jsonPath("$.cymbal.id").value(cymbal));
    assertThat(count("identity.qr_label")).isEqualTo(1);
  }

  @Test
  void aLabelInAnUncertainGroupIsConfirmedByTheOwner() throws Exception {
    photo(QrPictures.back());
    String back = photo(QrPictures.back(A));
    photo(QrPictures.back(B));
    ai.grouping =
        """
        {"groups":[{"files":[1,2],"confidence":"MEDIUM","evidence":"Same colour"},
          {"files":[3],"confidence":"LOW","evidence":"Alone"}]}
        """;
    List<String> drafts = scan();
    labels(drafts.get(0)).andExpect(jsonPath("$.found[0].unsure").value(true));
    // The only photo of a cymbal can't show another one.
    labels(drafts.get(1)).andExpect(jsonPath("$.found[0].unsure").value(false));
    assertCode(approve(drafts.get(0), take(A)), 409, "label_unchecked");

    // Moved by the owner, the label goes along and is certain. Now there are two in one place.
    send(
            post(path("/photos/move")),
            "{'photos':['%s'],'draftId':'%s'}".formatted(back, drafts.get(1)))
        .andExpect(status().isNoContent());
    worker.drain();
    labels(drafts.get(0)).andExpect(jsonPath("$.found", hasSize(0)));
    labels(drafts.get(1))
        .andExpect(jsonPath("$.found[*].payload", containsInAnyOrder(A, B)))
        .andExpect(jsonPath("$.found[0].unsure").value(false))
        .andExpect(jsonPath("$.found[1].unsure").value(false));
    approve(drafts.get(0), "null").andExpect(status().isOk());
  }

  @Test
  void aRegistrationThatFailsLeavesTheLabelFree() throws Exception {
    photo(QrPictures.back(A));
    String draft = scanned().getFirst();
    String withPrice = "{'PRICE':'20'}";
    assertCode(approve(draft, take(A), withPrice), 422, "currency_required");
    assertThat(cymbals()).isZero();
    assertThat(count("identity.qr_label")).isZero();
    approve(draft, take(A), "{'PRICE':'20','CURRENCY':'EUR'}").andExpect(status().isOk());
    resolve(A).andExpect(jsonPath("$.status").value("ASSIGNED"));
  }

  @Test
  void twoAtOnceNeverShareALabelAndLeaveNoHalfCymbal() throws Exception {
    photo(QrPictures.back(A));
    photo(QrPictures.back(A));
    photo(QrPictures.back());
    List<String> drafts = scanned("[1]", "[2]", "[3]");
    // The model is in the catalog from here on, so that only the label is left to compete for.
    approve(drafts.get(2), "null").andExpect(status().isOk());
    List<Integer> answers =
        atOnce(
            List.of(
                () -> answerTo(drafts.get(0), checked(A)),
                () -> answerTo(drafts.get(1), checked(A))));
    assertThat(answers).containsExactlyInAnyOrder(200, 409);
    assertThat(cymbals()).isEqualTo(2);
    assertThat(count("identity.qr_label")).isEqualTo(1);

    // The same draft sent twice at once.
    String left =
        jdbc.queryForObject(
            "select id::text from aiingestion.session where status <> 'CONFIRMED'", String.class);
    String other = "{'payload':'" + B + "','scanned':true}";
    atOnce(List.of(() -> answerTo(left, other), () -> answerTo(left, other)));
    assertThat(cymbals()).isEqualTo(3);
    assertThat(count("identity.qr_label")).isEqualTo(2);
  }

  @Test
  void theCompleteFormDecidesInTheSameWay() throws Exception {
    photo(QrPictures.back(A));
    String draft = scanned().getFirst();
    approve(draft, "null").andExpect(status().isConflict());
    String brand = read(send(post("/api/manufacturers"), "{'name':'Zildjian'}"), "$.id");
    String model =
        read(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'A','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)),
            "$.id");
    ApprovedPrice.forModel(mvc, jdbc, draft, model);
    String confirmation = "{'details':{'modelId':'%s'},'decisions':[]%s}";
    sheet(draft, confirmation.formatted(model, ""));
    register(draft).andExpect(jsonPath("$[0].problem").isNotEmpty());
    assertThat(cymbals()).isZero();
    sheet(draft, confirmation.formatted(model, ",'label':" + take(A)));
    String cymbal = read(register(draft), "$[0].cymbalId");
    assertThat(read(register(draft), "$[0].cymbalId")).isEqualTo(cymbal);
    resolve(A).andExpect(jsonPath("$.cymbal.id").value(cymbal));

    // A draft without a scan, such as one from an email. Receipts have codes of their own.
    String single = read(send(post("/api/ingestions"), ""), "$.id");
    ApprovedPrice.forModel(mvc, jdbc, single, model);
    String files = "/api/ingestions/" + single + "/files";
    upload(files, "'kind':'PHOTO',", QrPictures.back(B));
    String confirm = "/api/ingestions/" + single + "/confirmation";
    labels(single).andExpect(jsonPath("$.searching").value(true));
    assertCode(send(post(confirm), confirmation.formatted(model, "")), 409, "files_not_ready");
    upload(files, "'kind':'EVIDENCE',", QrPictures.back("https://shop.example/receipt/1"));
    worker.drain();
    labels(single).andExpect(jsonPath("$.found[*].payload", contains(B)));
    String purchase = ",'acquisition':{'source':'EBAY'},'label':" + take(B);
    String other = read(send(post(confirm), confirmation.formatted(model, purchase)), "$.cymbalId");
    resolve(B).andExpect(jsonPath("$.cymbal.id").value(other));
  }

  @Test
  void aPhotoThatIsGoneTakesItsLabelAlong() throws Exception {
    photo(QrPictures.back(A));
    photo(QrPictures.back(A));
    List<String> drafts = scanned("[1]", "[2]");
    send(delete(path("/drafts/" + drafts.get(1))), "").andExpect(status().isNoContent());
    labels(drafts.get(0)).andExpect(jsonPath("$.found[0].alsoIn", hasSize(0)));
    approve(drafts.get(0), take(A)).andExpect(status().isOk());
  }

  @Test
  void onlyTheOwnerSeesTheCodes() throws Exception {
    photo(QrPictures.back(A));
    String draft = scanned().getFirst();
    mvc.perform(
            get("/api/ingestions/" + draft + "/labels")
                .with(SecurityMockMvcRequestPostProcessors.anonymous()))
        .andExpect(status().isUnauthorized());
  }

  private static String take(String payload) {
    return "{'payload':'" + payload + "'}";
  }

  private static String checked(String payload) {
    return "{'payload':'" + payload + "','checked':true}";
  }

  /** Sorted by the analyst, who is sure about it. */
  private List<String> scanned(String... groups) throws Exception {
    ai.grouping =
        List.of(groups).stream()
            .map(files -> "{\"files\":" + files + ",\"confidence\":\"HIGH\",\"evidence\":\"Logo\"}")
            .collect(Collectors.joining(",", "{\"groups\":[", "]}"));
    return scan();
  }

  private List<String> scan() throws Exception {
    worker.drain();
    send(post(path("/scan")), "").andExpect(status().isAccepted());
    worker.drain();
    List<String> drafts = JsonPath.read(body(mvc.perform(get(path("")))), "$.drafts[*].id");
    for (String draft : drafts) {
      ApprovedPrice.approve(
          mvc,
          draft,
          "'manufacturer':'Paiste','productLine':'2002','modelName':'Crash','type':'CRASH','diameterInches':18");
    }
    return drafts;
  }

  private ResultActions approve(String draft, String label) throws Exception {
    return approve(draft, label, "{}");
  }

  private int answerTo(String draft, String label) throws Exception {
    return approve(draft, label).andReturn().getResponse().getStatus();
  }

  private ResultActions approve(String draft, String label, String entered) throws Exception {
    List<String> proposals =
        JsonPath.read(
            body(mvc.perform(get("/api/ingestions/" + draft).with(owner()))), "$.proposals[*].id");
    return mvc.perform(
        post(path("/drafts/" + draft + "/approval"))
            .with(owner())
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{'proposals':[%s],'entered':%s,'label':%s}"
                    .formatted(
                        proposals.stream()
                            .map(each -> "'" + each + "'")
                            .collect(Collectors.joining(",")),
                        entered,
                        label)
                    .replace('\'', '"')));
  }

  private List<Integer> atOnce(List<Callable<Integer>> requests) throws Exception {
    CyclicBarrier start = new CyclicBarrier(requests.size());
    try (var threads = Executors.newFixedThreadPool(requests.size())) {
      List<Future<Integer>> running = new ArrayList<>();
      for (Callable<Integer> request : requests) {
        running.add(
            threads.submit(() -> {
              start.await();
              return request.call();
            }));
      }
      List<Integer> answers = new ArrayList<>();
      for (Future<Integer> each : running) {
        answers.add(each.get());
      }
      return answers;
    }
  }

  /** Other threads don't know the user of this test. */
  private static SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor owner() {
    return SecurityMockMvcRequestPostProcessors.user("owner").roles("ADMIN");
  }

  private void sheet(String draft, String confirmation) throws Exception {
    send(
            put(path("/drafts/" + draft + "/sheet")),
            "{'form':'{}','confirmation':" + confirmation + "}")
        .andExpect(status().isNoContent());
  }

  private ResultActions register(String draft) throws Exception {
    return send(post(path("/registrations")), "{'drafts':['" + draft + "']}");
  }

  private ResultActions labels(String draft) throws Exception {
    return mvc.perform(get("/api/ingestions/" + draft + "/labels")).andExpect(status().isOk());
  }

  private ResultActions look(String draft, String payload) throws Exception {
    return send(post("/api/ingestions/" + draft + "/labels/look"), "{'payload':'" + payload + "'}");
  }

  private ResultActions resolve(String payload) throws Exception {
    return send(post("/api/qr-labels/resolve"), "{'payload':'" + payload + "'}");
  }

  private int cymbals() {
    return count("collection.cymbal_asset");
  }

  private int count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Integer.class);
  }

  private String photo(byte[] content) throws Exception {
    return upload(path("/files"), "", content);
  }

  private String upload(String to, String kind, byte[] content) throws Exception {
    String permission =
        body(
            send(
                    post(to),
                    "{%s'fileName':'a.png','contentType':'image/png','sizeBytes':%d}"
                        .formatted(kind, content.length))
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
