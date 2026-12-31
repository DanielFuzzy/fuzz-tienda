package com.cymbalvault.studio.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.CutOutServiceStub;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.application.OutboxHandler.Queue;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;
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
@WithMockUser(username = "owner", roles = "ADMIN")
class ShootApiIT {

  private static final String BUILT_IN = "5ce00000-0000-4000-8000-000000000002";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired CutOutServiceStub cutter;
  @Autowired AiServiceStub ai;

  private final HttpClient browser = HttpClient.newHttpClient();
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute(
        "truncate studio.shot, studio.shoot, studio.sight, studio.photo, studio.look, studio.background, studio.composition");
    jdbc.update("delete from studio.scene where origin <> 'BUILT_IN'");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate storage.placement, storage.movement");
    jdbc.execute("truncate collection.manufacturer cascade");
    cutter.reset();
    ai.reset();
    String brand = id(send(post("/api/manufacturers"), "{'name':'Sabian'}"));
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'B8','name':'Crash','type':'CRASH','diameterInches':16}"
                    .formatted(brand)));
    cymbal =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
  }

  @Test
  void aPhotoshootGoesFromTheRealPhotoToTheOwnersApproval() throws Exception {
    byte[] original = noise(600);
    accepted(original, "FRONT");
    String shoot = plan("DARK_PREMIUM");
    shoots()
        .andExpect(jsonPath("$.stand").value("BOOM"))
        .andExpect(jsonPath("$.shoots[0].status").value("DRAFT"))
        .andExpect(jsonPath("$.shoots[0].createdBy").value("owner"))
        .andExpect(jsonPath("$.shoots[0].pictures.length()").value(6))
        .andExpect(jsonPath("$.shoots[0].pictures[0].status").value("PLANNED"))
        .andExpect(jsonPath("$.shoots[0].pictures[2].role").value("REVERSE"))
        .andExpect(jsonPath("$.shoots[0].pictures[2].status").value("NOT_AVAILABLE"));
    act(shoot, "start", ",'sceneId':'" + BUILT_IN + "'").andExpect(status().isAccepted());
    worker.drain();
    String view =
        body(
            shoots()
                .andExpect(jsonPath("$.shoots[0].status").value("REVIEW"))
                .andExpect(jsonPath("$.shoots[0].live").value(false))
                .andExpect(jsonPath("$.shoots[0].pictures[0].stand").value("BOOM"))
                .andExpect(jsonPath("$.shoots[0].pictures[0].status").value("REVIEW")));
    assertThat(ai.paintings).as("an existing room costs nothing").isEmpty();
    assertThat(new String(download(JsonPath.read(view, "$.shoots[0].pictures[0].large")), 8, 4))
        .isEqualTo("WEBP");
    assertThat(published()).isZero();

    String hero = JsonPath.read(view, "$.shoots[0].pictures[0].id");
    assertCode(act(shoot, "publication", ""), 422, "shoot_not_approved");
    act(shoot, "pictures/" + hero + "/approval", "").andExpect(status().isNoContent());
    shoots().andExpect(jsonPath("$.shoots[0].status").value("PARTIALLY_APPROVED"));
    assertThat(published()).isZero();
    act(shoot, "publication", "").andExpect(status().isNoContent());
    shoots()
        .andExpect(jsonPath("$.shoots[0].status").value("APPROVED"))
        .andExpect(jsonPath("$.shoots[0].approvedBy").value("owner"))
        .andExpect(jsonPath("$.shoots[0].live").value(true));
    assertThat(published()).isOne();

    // The uploaded photo is still the very same file.
    String link =
        JsonPath.read(
            body(mvc.perform(get("/api/cymbals/" + cymbal + "/media"))), "$[0].links.download");
    assertThat(download(link)).isEqualTo(original);
  }

  @Test
  void anApprovedPhotoshootStaysUntilAnotherOneIsApproved() throws Exception {
    accepted(noise(600), "FRONT");
    String first = published("DARK_PREMIUM");
    String second = plan("DARK_PREMIUM");
    act(second, "start", ",'sceneId':'" + BUILT_IN + "'");
    worker.drain();
    assertThat(shownShoot()).as("a new draft changes nothing").isEqualTo(first);
    approveHero(second);
    assertThat(shownShoot()).isEqualTo(first);
    act(second, "publication", "").andExpect(status().isNoContent());
    assertThat(shownShoot()).isEqualTo(second);

    // Going back is possible, because nothing was thrown away.
    act(first, "publication", "").andExpect(status().isNoContent());
    assertThat(shownShoot()).isEqualTo(first);
    act(first, "withdrawal", "").andExpect(status().isNoContent());
    assertThat(published()).isZero();
  }

  @Test
  void makingOnePictureAgainKeepsTheOthersAndTheOldVersion() throws Exception {
    accepted(noise(600), "FRONT");
    String shoot = published("DARK_PREMIUM");
    act(shoot, "pictures", ",'role':'HERO'").andExpect(status().isAccepted());
    assertCode(act(shoot, "pictures", ",'role':'HERO'"), 409, "studio_busy");
    worker.drain();
    String view =
        body(
            shoots()
                .andExpect(jsonPath("$.shoots[0].pictures.length()").value(7))
                .andExpect(jsonPath("$.shoots[0].pictures[0].published").value(true))
                .andExpect(jsonPath("$.shoots[0].pictures[1].number").value(2))
                .andExpect(jsonPath("$.shoots[0].pictures[1].status").value("REVIEW")));
    String again = JsonPath.read(view, "$.shoots[0].pictures[1].id");
    act(shoot, "pictures/" + again + "/rejection", "").andExpect(status().isNoContent());
    assertThat(published()).isOne();
    assertCode(act(shoot, "pictures", ",'role':'REVERSE'"), 422, "shot_without_photo");
  }

  @Test
  void aRoomIsPaintedOnceWithoutEverSeeingTheCymbal() throws Exception {
    accepted(noise(600), "FRONT");
    String shoot = plan("VINTAGE_STUDIO");
    assertCode(act(shoot, "start", ",'sceneId':'" + BUILT_IN + "'"), 404, "scene_not_found");
    act(shoot, "start", "").andExpect(status().isAccepted());
    ai.painted = picture(1024, 1536);
    worker.drain();
    shoots()
        .andExpect(jsonPath("$.painter.available").value(true))
        .andExpect(jsonPath("$.shoots[0].status").value("REVIEW"));
    assertThat(ai.paintings).hasSize(1);
    assertThat(ai.paintings.getFirst())
        .contains("vintage recording studio", "Absolutely no cymbal")
        .doesNotContain("Sabian", "B8", "Crash", "base64");
    String scenes =
        body(
            mvc.perform(get("/api/studio/scenes"))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[?(@.origin == 'GENERATED')].provider").value("OpenAI")));
    String room =
        JsonPath.<List<String>>read(scenes, "$[?(@.origin == 'GENERATED')].id").getFirst();

    // The next photoshoot can use the same room for nothing.
    String next = plan("VINTAGE_STUDIO");
    act(next, "start", ",'sceneId':'" + room + "'").andExpect(status().isAccepted());
    worker.drain();
    assertThat(ai.paintings).hasSize(1);
  }

  @Test
  void aFailedRoomIsExplainedAndCanBeTriedAgain() throws Exception {
    accepted(noise(600), "FRONT");
    String shoot = plan("CLEAN_STUDIO");
    ai.paintStatus = 401;
    act(shoot, "start", "");
    worker.drain();
    shoots()
        .andExpect(jsonPath("$.shoots[0].status").value("FAILED"))
        .andExpect(
            jsonPath("$.shoots[0].failure")
                .value("OpenAI did not accept the API key. Check the setup of the vault"));
    ai.reset();
    ai.painted = picture(1024, 1536);
    act(shoot, "start", "").andExpect(status().isAccepted());
    worker.drain();
    shoots().andExpect(jsonPath("$.shoots[0].status").value("REVIEW"));
  }

  @Test
  void theOwnersOwnRoomAndPlanAreUsed() throws Exception {
    String front = accepted(noise(600), "FRONT");
    String back = accepted(noise(610), "BACK");
    String room =
        id(
            mvc.perform(
                post("/api/studio/scenes")
                    .param("style", "CLEAN_STUDIO")
                    .with(csrfCookie())
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .content(picture(900, 1200))));
    String shoot = plan("CLEAN_STUDIO");
    assertCode(replan(shoot, "'REVERSE':'" + front + "'", "NONE"), 422, "shot_not_shown");
    assertCode(replan(shoot, "", "NONE"), 422, "shoot_empty");
    replan(shoot, "'REVERSE':'" + back + "'", "NONE").andExpect(status().isNoContent());
    act(shoot, "start", ",'sceneId':'" + room + "'").andExpect(status().isAccepted());
    assertCode(replan(shoot, "'REVERSE':'" + back + "'", "NONE"), 409, "stale_version");
    worker.drain();
    shoots()
        .andExpect(jsonPath("$.shoots[0].pictures[0].status").value("NOT_AVAILABLE"))
        .andExpect(jsonPath("$.shoots[0].pictures[2].status").value("REVIEW"))
        .andExpect(jsonPath("$.shoots[0].pictures[2].stand").value("NONE"));
  }

  @Test
  void visitorsSeeOnlyWhatWasPublished() throws Exception {
    accepted(noise(600), "FRONT");
    place(cymbal);
    String before = body(visit(""));
    String plain = JsonPath.read(before, "$.photos[0]");
    assertThat(JsonPath.<Object>read(before, "$.stage")).isNull();

    String shoot = plan("DARK_PREMIUM");
    act(shoot, "start", ",'sceneId':'" + BUILT_IN + "'");
    worker.drain();
    approveHero(shoot);
    String hero =
        jdbc.queryForObject("select id::text from studio.shot where role = 'HERO'", String.class);
    assertThat(body(visit(""))).as("approved but not published").isEqualTo(before);
    for (String part : List.of("", "/small", "/stage", "/cymbal")) {
      visit("/photos/" + hero + part).andExpect(status().isNotFound());
    }

    act(shoot, "publication", "").andExpect(status().isNoContent());
    String after = body(visit(""));
    // The photo that it shows is no second picture beside it.
    assertThat(JsonPath.<List<String>>read(after, "$.photos")).containsExactly(hero);
    assertThat(JsonPath.<String>read(after, "$.exhibit.photo")).isEqualTo(hero);
    assertThat(JsonPath.<String>read(after, "$.stage.photo")).isEqualTo(hero);
    assertThat(JsonPath.<Double>read(after, "$.stage.width")).isBetween(0.6, 0.8);
    assertThat(after).doesNotContain(shoot, "OpenAI", "DARK_PREMIUM", "checksum");
    for (String part : List.of("", "/small", "/stage", "/cymbal")) {
      visit("/photos/" + hero + part)
          .andExpect(status().isOk())
          .andExpect(content().contentType("image/webp"));
    }

    act(shoot, "withdrawal", "");
    assertThat(JsonPath.<List<String>>read(body(visit("")), "$.photos")).containsExactly(plain);
    visit("/photos/" + hero).andExpect(status().isNotFound());
  }

  @Test
  void recordingsArePlayedInASceneOfTheirOwn() throws Exception {
    accepted(noise(600), "FRONT");
    place(cymbal);
    shoots()
        .andExpect(jsonPath("$.suggested").value("CLEAN_STUDIO"))
        .andExpect(jsonPath("$.photos[0].angle.fit").value("POOR"))
        .andExpect(jsonPath("$.photos[0].angle.holeFound").value(true));
    String shoot = published("DARK_PREMIUM");
    String hero = shot("HERO");
    String playing = shot("PLAYING");
    visit("/photos/" + playing + "/mount").andExpect(status().isNotFound());
    assertThat(JsonPath.<String>read(body(visit("")), "$.stage.photo")).isEqualTo(hero);

    act(shoot, "pictures/" + playing + "/approval", "").andExpect(status().isNoContent());
    act(shoot, "publication", "").andExpect(status().isNoContent());
    String shown = body(visit(""));
    assertThat(JsonPath.<String>read(shown, "$.stage.photo")).isEqualTo(playing);
    assertThat(JsonPath.<Boolean>read(shown, "$.stage.rim.held")).isTrue();
    assertThat(JsonPath.<Double>read(shown, "$.stage.rim.holeX")).isBetween(0.48, 0.52);
    assertThat(JsonPath.<List<String>>read(shown, "$.photos"))
        .as("not among the photos")
        .containsExactly(hero);
    assertThat(shown).doesNotContain("hecksum", "warmth", "sight");
    for (String part : List.of("/stage", "/cymbal", "/mount")) {
      visit("/photos/" + playing + part)
          .andExpect(status().isOk())
          .andExpect(content().contentType("image/webp"));
    }
    shoots()
        .andExpect(jsonPath("$.shoots[0].pictures[5].role").value("PLAYING"))
        .andExpect(jsonPath("$.shoots[0].pictures[5].angle.elevation").isNumber())
        .andExpect(jsonPath("$.shoots[0].pictures[5].scenery.standVersion").isNumber());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from studio.shot where role = 'PLAYING'"
                    + " and length(mask_checksum) = 64 and stand_version is not null",
                Long.class))
        .isOne();
  }

  private String shot(String role) {
    return jdbc.queryForObject(
        "select id::text from studio.shot where role = ?", String.class, role);
  }

  @Test
  void withoutAnAcceptedPhotoThereIsNoPhotoshoot() throws Exception {
    assertCode(
        send(post("/api/cymbals/" + cymbal + "/shoots"), "{'style':'DARK_PREMIUM'}"),
        422,
        "shoot_without_photos");
  }

  @Test
  void onlyTheOwnerGetsHere() throws Exception {
    accepted(noise(600), "FRONT");
    String shoot = plan("DARK_PREMIUM");
    for (String address :
        List.of(
            "/api/cymbals/" + cymbal + "/shoots",
            "/api/studio/scenes",
            "/api/studio/scenes/" + BUILT_IN + "/picture")) {
      mvc.perform(get(address).with(anonymous())).andExpect(status().isUnauthorized());
      mvc.perform(get(address)).andExpect(status().isOk());
    }
    for (String action : List.of("start", "publication", "pictures", "withdrawal")) {
      mvc.perform(
              post("/api/studio/shoots/" + shoot + "/" + action)
                  .with(anonymous())
                  .with(csrfCookie())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isUnauthorized());
    }
  }

  /** The id of the cut-out photo. */
  private String accepted(byte[] content, String view) throws Exception {
    String media = photo(cymbal, content);
    start(media);
    worker.drain();
    String all = body(mvc.perform(get("/api/cymbals/" + cymbal + "/studio")));
    String id =
        JsonPath.<List<String>>read(all, "$.photos[?(@.sourceId == '" + media + "')].id")
            .getFirst();
    int version =
        JsonPath.<List<Integer>>read(all, "$.photos[?(@.sourceId == '" + media + "')].version")
            .getFirst();
    send(
            post("/api/studio/photos/" + id + "/acceptance"),
            "{'view':'%s','version':%d}".formatted(view, version))
        .andExpect(status().isNoContent());
    worker.drain();
    return id;
  }

  /** Only what stands in a case is shown to visitors. */
  private void place(String id) throws Exception {
    String drawer = "d0000000-0000-4000-8000-000000000001";
    Long version =
        jdbc.queryForObject(
            "select version from storage.drawer where id = ?::uuid", Long.class, drawer);
    send(
            post("/api/cymbals/" + id + "/drawer/placement"),
            "{'drawerId':'%s','drawerVersion':%d,'compartment':1,'frontToBack':0}"
                .formatted(drawer, version))
        .andExpect(status().is2xxSuccessful());
  }

  private ResultActions visit(String path) throws Exception {
    return mvc.perform(get("/api/showroom/cymbals/" + cymbal + path).with(anonymous()));
  }

  private String plan(String style) throws Exception {
    return id(send(post("/api/cymbals/" + cymbal + "/shoots"), "{'style':'" + style + "'}"));
  }

  private String published(String style) throws Exception {
    String shoot = plan(style);
    act(shoot, "start", ",'sceneId':'" + BUILT_IN + "'");
    worker.drain();
    approveHero(shoot);
    act(shoot, "publication", "").andExpect(status().isNoContent());
    return shoot;
  }

  private void approveHero(String shoot) throws Exception {
    String hero =
        JsonPath.<List<String>>read(
                body(shoots()), "$.shoots[?(@.id == '" + shoot + "')].pictures[0].id")
            .getFirst();
    act(shoot, "pictures/" + hero + "/approval", "").andExpect(status().isNoContent());
  }

  private long published() {
    return jdbc.queryForObject("select count(*) from studio.shot where published", Long.class);
  }

  private String shownShoot() {
    return jdbc.queryForObject(
        "select shoot_id::text from studio.shot where published", String.class);
  }

  private ResultActions replan(String shoot, String photos, String stand) throws Exception {
    return send(
        put("/api/studio/shoots/" + shoot + "/plan"),
        "{'photos':{%s},'stand':'%s','version':%d}".formatted(photos, stand, version(shoot)));
  }

  private ResultActions act(String shoot, String action, String more) throws Exception {
    return send(
        post("/api/studio/shoots/" + shoot + "/" + action),
        "{'version':%d%s}".formatted(version(shoot), more));
  }

  private long version(String shoot) {
    return jdbc.queryForObject(
        "select version from studio.shoot where id = ?::uuid", Long.class, shoot);
  }

  private ResultActions shoots() throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbal + "/shoots")).andExpect(status().isOk());
  }

  private static byte[] noise(int side) throws Exception {
    Random random = new Random(side);
    BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
    for (int i = 0; i < side * side; i++) {
      // With a hole in the middle, as every cymbal has one.
      boolean hole = Math.hypot(i % side - side / 2.0, i / side - side / 2.0) < 0.013 * side;
      image.setRGB(i % side, i / side, hole ? 0 : random.nextInt(0x1000000));
    }
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(image, "png", png);
    return png.toByteArray();
  }

  private static byte[] picture(int width, int height) throws Exception {
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", png);
    return png.toByteArray();
  }

  private byte[] download(String link) throws Exception {
    return browser
        .send(HttpRequest.newBuilder(URI.create(link)).build(), BodyHandlers.ofByteArray())
        .body();
  }

  private String photo(String owner, byte[] content) throws Exception {
    String permission =
        body(
            send(
                post("/api/cymbals/" + owner + "/media"),
                "{'kind':'PHOTO','fileName':'ride.png','contentType':'image/png','sizeBytes':%d}"
                    .formatted(content.length)));
    browser.send(
        HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
            .header("Content-Type", "image/png")
            .PUT(BodyPublishers.ofByteArray(content))
            .build(),
        BodyHandlers.discarding());
    String id = JsonPath.read(permission, "$.id");
    send(post("/api/media/" + id + "/completion"), "").andExpect(status().isNoContent());
    worker.drain(Queue.WAITING);
    worker.drain(Queue.QUICK);
    return id;
  }

  private ResultActions start(String... media) throws Exception {
    return send(
        post("/api/cymbals/" + cymbal + "/studio"),
        "{'mediaIds':['" + String.join("','", media) + "']}");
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
