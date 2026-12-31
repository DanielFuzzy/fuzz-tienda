package com.cymbalvault.studio.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.CutOutServiceStub;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.application.OutboxHandler.Queue;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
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
@WithMockUser(roles = "ADMIN")
class StudioApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired CutOutServiceStub service;

  private final HttpClient browser = HttpClient.newHttpClient();
  private String model;
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute(
        "truncate studio.shot, studio.sight, studio.photo, studio.look, studio.background, studio.composition");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    service.reset();
    String brand = id(send(post("/api/manufacturers"), "{'name':'Meinl'}"));
    model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'HCS','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)));
    cymbal = cymbal();
  }

  @Test
  void photoIsCutOutAndTheOwnerSaysWhatItShows() throws Exception {
    String photo = photo(cymbal);
    start(photo).andExpect(status().isAccepted());
    start(photo).andExpect(status().isAccepted());
    studio()
        .andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.photos.length()").value(1))
        .andExpect(jsonPath("$.photos[0].status").value("ANALYZING"));
    worker.drain();

    assertThat(service.authorization).isEqualTo("Bearer test-token");
    assertThat(service.pictures).hasSize(1);
    assertThat(new String(service.pictures.getFirst(), 1, 3, StandardCharsets.US_ASCII))
        .isEqualTo("PNG");
    String view =
        body(
            studio()
                .andExpect(jsonPath("$.photos[0].status").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.photos[0].sourceId").value(photo))
                .andExpect(jsonPath("$.photos[0].view").doesNotExist())
                .andExpect(jsonPath("$.photos[0].choices.length()").value(3))
                .andExpect(jsonPath("$.photos[0].concerns").isEmpty()));
    var preview =
        browser.send(
            HttpRequest.newBuilder(URI.create(JsonPath.read(view, "$.photos[0].preview"))).build(),
            BodyHandlers.ofByteArray());
    assertThat(preview.body()).isEqualTo(CutOutServiceStub.PREVIEW);

    String id = JsonPath.read(view, "$.photos[0].id");
    assertCode(accept(id, "DETAIL_EDGE", 1), 422, "studio_not_close");
    assertCode(accept(id, "BACK", 0), 409, "stale_version");
    accept(id, "BACK", 1).andExpect(status().isNoContent());
    studio()
        .andExpect(jsonPath("$.photos[0].status").value("ACCEPTED"))
        .andExpect(jsonPath("$.photos[0].view").value("BACK"));
  }

  @Test
  void rejectedPhotoDisappearsAndCanBeStartedAgain() throws Exception {
    String photo = photo(cymbal);
    start(photo);
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    assertCode(send(post("/api/studio/photos/" + id + "/rejection"), ""), 409, "studio_busy");
    worker.drain();
    send(post("/api/studio/photos/" + id + "/rejection"), "").andExpect(status().isNoContent());
    studio().andExpect(jsonPath("$.photos").isEmpty());
    start(photo);
    studio().andExpect(jsonPath("$.photos.length()").value(1));
  }

  @Test
  void oneBadPhotoDoesNotStopTheOthersAndLookalikesAreNamed() throws Exception {
    start(photo(cymbal), photo(cymbal), photo(cymbal));
    service.status = 422;
    service.problem = "The picture is too small";
    // The first one fails for good, then the service works.
    worker.drain(Queue.HEAVY);
    studio().andExpect(jsonPath("$.photos[?(@.status == 'FAILED')]").isNotEmpty());
    service.reset();
    service.closeUp();
    String first = JsonPath.read(body(studio()), "$.photos[0].id");
    String second = JsonPath.read(body(studio()), "$.photos[1].id");
    studio().andExpect(jsonPath("$.photos[0].failure").value("The picture is too small"));
    send(post("/api/studio/photos/" + first + "/retry"), "").andExpect(status().isNoContent());
    send(post("/api/studio/photos/" + second + "/retry"), "").andExpect(status().isNoContent());
    worker.drain();
    studio()
        .andExpect(jsonPath("$.photos[0].status").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.photos[0].choices.length()").value(4))
        .andExpect(jsonPath("$.photos[0].concerns[0]").value("SIMILAR_PHOTO"))
        .andExpect(jsonPath("$.photos[2].status").value("FAILED"));
  }

  @Test
  void brokenServiceIsRetriedAndFinallyGivenUp() throws Exception {
    start(photo(cymbal));
    service.status = 500;
    for (int attempt = 0; attempt < 5; attempt++) {
      studio().andExpect(jsonPath("$.photos[0].status").value("ANALYZING"));
      jdbc.update("update messaging.outbox set available_at = now() - interval '1 second'");
      worker.drain();
    }
    studio()
        .andExpect(jsonPath("$.photos[0].status").value("FAILED"))
        .andExpect(
            jsonPath("$.photos[0].failure")
                .value("The photo could not be cut out. Try again later"));
  }

  @Test
  void wrongTokenAndEmptyPhotosAreExplained() throws Exception {
    start(photo(cymbal));
    service.status = 401;
    worker.drain();
    studio()
        .andExpect(
            jsonPath("$.photos[0].failure")
                .value("The cut-out service refused the vault. Check the setup"));
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    service.reset();
    service.nothing();
    send(post("/api/studio/photos/" + id + "/retry"), "");
    worker.drain();
    studio().andExpect(jsonPath("$.photos[0].failure").value("No cymbal was found in this photo"));
  }

  @Test
  void onlyPhotosOfThisCymbalAreTakenAndRemovedOnesVanish() throws Exception {
    String other = photo(cymbal());
    assertCode(start(other), 404, "media_not_found");
    send(post("/api/cymbals/" + cymbal + "/studio"), "{'mediaIds':[]}")
        .andExpect(status().isBadRequest());

    String photo = photo(cymbal);
    start(photo);
    send(delete("/api/media/" + photo), "").andExpect(status().isNoContent());
    worker.drain();
    studio().andExpect(jsonPath("$.photos").isEmpty());
    assertThat(jdbc.queryForObject("select count(*) from messaging.outbox", Long.class)).isZero();
  }

  @Test
  void approvedPictureJoinsThePhotosOfTheCymbal() throws Exception {
    background("SINGLE_CYMBAL", 0.5, 0.86, "20");
    logo(picture(300, 100)).andExpect(status().isNoContent());
    String source = photo(cymbal);
    start(source);
    worker.drain();
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    accept(id, "FRONT", 1).andExpect(status().isNoContent());
    studio().andExpect(jsonPath("$.photos[0].status").value("COMPOSING"));
    worker.drain();

    String view = body(studio().andExpect(jsonPath("$.photos[0].status").value("COMPOSED")));
    byte[] png = download(JsonPath.read(view, "$.photos[0].result.picture"));
    BufferedImage made = ImageIO.read(new ByteArrayInputStream(png));
    assertThat(made.getWidth()).isEqualTo(made.getHeight());
    int version = JsonPath.read(view, "$.photos[0].version");
    assertCode(approve(id, version - 1), 409, "stale_version");
    approve(id, version).andExpect(status().isNoContent());
    assertCode(approve(id, version + 1), 409, "stale_version");
    worker.drain();
    mvc.perform(get("/api/cymbals/" + cymbal + "/media"))
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[?(@.kind == 'STUDIO')].status").value("READY"))
        .andExpect(jsonPath("$[?(@.kind == 'STUDIO')].fileName").value("ride-studio.png"))
        .andExpect(jsonPath("$[?(@.kind == 'STUDIO')].derivedFrom").value(source))
        .andExpect(jsonPath("$[?(@.kind == 'PHOTO')].cover").value(true));

    // Made again with another background. The approved picture stays.
    send(post("/api/studio/photos/" + id + "/composition"), "").andExpect(status().isAccepted());
    worker.drain();
    studio().andExpect(jsonPath("$.photos[0].status").value("COMPOSED"));
    mvc.perform(get("/api/cymbals/" + cymbal + "/media"))
        .andExpect(jsonPath("$.length()").value(2));
  }

  @Test
  void acceptedPhotosWaitUntilThereIsABackground() throws Exception {
    start(photo(cymbal));
    worker.drain();
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    accept(id, "FRONT", 1);
    studio().andExpect(jsonPath("$.photos[0].status").value("ACCEPTED"));
    assertCode(
        send(post("/api/studio/photos/" + id + "/composition"), ""), 422, "studio_no_background");

    // So large that the logo would cover it.
    logo(picture(300, 100));
    background("SINGLE_CYMBAL", 0.52, 0.96, "20");
    send(post("/api/studio/photos/" + id + "/composition"), "").andExpect(status().isAccepted());
    worker.drain();
    studio()
        .andExpect(jsonPath("$.photos[0].status").value("ACCEPTED"))
        .andExpect(jsonPath("$.photos[0].earlier").isEmpty())
        .andExpect(
            jsonPath("$.photos[0].failure")
                .value("The logo would cover the cymbal. Make the cymbal smaller or move it"));
  }

  @Test
  void picturesCanVaryAndEveryOneCanBeMadeAgain() throws Exception {
    String first = background("SINGLE_CYMBAL", 0.45, 0.6, "20");
    String second = background("SINGLE_CYMBAL", 0.45, 0.6, "20");
    background("HI_HAT_PAIR_OVERLAPPED", 0.45, 0.6, "20");
    start(photo(cymbal));
    worker.drain();
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    accept(id, "FRONT", 1);
    worker.drain();
    String view =
        body(
            studio()
                .andExpect(jsonPath("$.photos[0].profile").value("SINGLE_CYMBAL"))
                .andExpect(jsonPath("$.photos[0].backgrounds.length()").value(2))
                .andExpect(jsonPath("$.photos[0].result.trueToSize").value(true)));
    String made = JsonPath.read(view, "$.photos[0].result.id");
    String used = JsonPath.read(view, "$.photos[0].result.backgroundId");
    byte[] picture = download(JsonPath.read(view, "$.photos[0].result.picture"));
    String other = used.equals(first) ? second : first;

    // By chance, but not the same background twice in a row.
    compose(id, "{}").andExpect(status().isAccepted());
    worker.drain();
    studio()
        .andExpect(jsonPath("$.photos[0].result.backgroundId").value(other))
        .andExpect(jsonPath("$.photos[0].earlier[0].id").value(made));
    compose(id, "{'backgroundId':'%s'}".formatted(other)).andExpect(status().isAccepted());
    worker.drain();
    studio()
        .andExpect(jsonPath("$.photos[0].result.backgroundId").value(other))
        .andExpect(jsonPath("$.photos[0].earlier.length()").value(2));

    // Setting a background up differently doesn't change what was made with it.
    change(used, "SINGLE_CYMBAL", 0.5, 0.4, "18", false).andExpect(status().isNoContent());
    assertCode(compose(id, "{'backgroundId':'%s'}".formatted(used)), 422, "studio_no_background");
    compose(id, "{'compositionId':'%s'}".formatted(made)).andExpect(status().isAccepted());
    worker.drain();
    view = body(studio().andExpect(jsonPath("$.photos[0].result.id").value(made)));
    assertThat(download(JsonPath.read(view, "$.photos[0].result.picture"))).isEqualTo(picture);
    assertThat(service.pictures).as("cut out only once").hasSize(1);
    assertCode(compose(id, "{'compositionId':'%s'}".formatted(first)), 404, "picture_not_found");
  }

  @Test
  void hiHatsTogetherAreOneObject() throws Exception {
    String photo = photo(cymbal);
    String path = "/api/cymbals/%s/studio";
    assertCode(
        send(post(path.formatted(cymbal)), "{'mediaIds':['%s'],'pair':true}".formatted(photo)),
        422,
        "studio_no_hi_hat");
    jdbc.execute("update collection.cymbal_model set type = 'HI_HAT', diameter_inches = 14");
    service.pair();
    background("SINGLE_CYMBAL", 0.45, 0.6, "20");
    String shared = background("HI_HAT_PAIR_OVERLAPPED", 0.45, 0.7, "20");
    send(post(path.formatted(cymbal)), "{'mediaIds':['%s'],'pair':true}".formatted(photo))
        .andExpect(status().isAccepted());
    worker.drain();
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    accept(id, "FRONT", 1).andExpect(status().isNoContent());
    worker.drain();
    studio()
        .andExpect(jsonPath("$.photos[0].profile").value("HI_HAT_PAIR_OVERLAPPED"))
        .andExpect(jsonPath("$.photos[0].status").value("COMPOSED"))
        .andExpect(jsonPath("$.photos[0].result.backgroundId").value(shared));
    mvc.perform(get("/api/studio/faces?cymbalIds=" + cymbal)).andExpect(jsonPath("$").isEmpty());
  }

  @Test
  void mainPhotoBecomesTheFrontWithoutAsking() throws Exception {
    String first = photo(cymbal);
    photo(cymbal);
    worker.drain();
    String view =
        body(
            studio()
                .andExpect(jsonPath("$.photos.length()").value(1))
                .andExpect(jsonPath("$.photos[0].sourceId").value(first))
                .andExpect(jsonPath("$.photos[0].automatic").value(true))
                .andExpect(jsonPath("$.photos[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$.photos[0].view").value("FRONT")));
    mvc.perform(get("/api/studio/faces?cymbalIds=" + cymbal))
        .andExpect(jsonPath("$[0].front").isNotEmpty());

    // It was the back after all. Nothing is started again, not even after discarding it.
    String id = JsonPath.read(view, "$.photos[0].id");
    accept(id, "BACK", JsonPath.read(view, "$.photos[0].version"));
    send(post("/api/studio/photos/" + id + "/rejection"), "").andExpect(status().isNoContent());
    send(post("/api/media/" + first + "/cover"), "").andExpect(status().isNoContent());
    worker.drain();
    studio().andExpect(jsonPath("$.photos").isEmpty());
  }

  @Test
  void aPhotoThatIsTurnedLaterIsCutOutAgain() throws Exception {
    // White above and black below.
    BufferedImage drawn = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
    for (int i = 0; i < 300 * 100; i++) {
      drawn.setRGB(i % 300, i / 300, 0xFFFFFF);
    }
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(drawn, "png", png);
    String photo = photo(cymbal, png.toByteArray());
    worker.drain();
    assertThat(topLeft(service.pictures.getFirst())).isEqualTo(0xFFFFFFFF);
    String before = JsonPath.read(body(studio()), "$.photos[0].id");

    String media = body(mvc.perform(get("/api/cymbals/" + cymbal + "/media")));
    send(
            put("/api/media/" + photo + "/orientation"),
            "{'turned':true,'version':%s}".formatted(JsonPath.<Integer>read(media, "$[0].version")))
        .andExpect(status().isNoContent());
    worker.drain();
    String view =
        body(
            studio()
                .andExpect(jsonPath("$.photos.length()").value(1))
                .andExpect(jsonPath("$.photos[0].sourceId").value(photo))
                .andExpect(jsonPath("$.photos[0].status").value("ACCEPTED")));
    assertThat(JsonPath.<String>read(view, "$.photos[0].id")).isNotEqualTo(before);
    assertThat(service.pictures).hasSize(2);
    assertThat(topLeft(service.pictures.getLast())).isEqualTo(0xFF000000);
    mvc.perform(get("/api/studio/faces?cymbalIds=" + cymbal))
        .andExpect(jsonPath("$[0].front").isNotEmpty());
  }

  private static int topLeft(byte[] png) throws Exception {
    return ImageIO.read(new ByteArrayInputStream(png)).getRGB(0, 0);
  }

  @Test
  void anotherMainPhotoIsCutOutAndDoubtfulOnesWait() throws Exception {
    photo(cymbal);
    worker.drain();
    String second = photo(cymbal);
    service.wholeCymbal(0.8);
    send(post("/api/media/" + second + "/cover"), "").andExpect(status().isNoContent());
    worker.drain();
    studio()
        .andExpect(jsonPath("$.photos.length()").value(2))
        .andExpect(jsonPath("$.photos[1].sourceId").value(second))
        .andExpect(jsonPath("$.photos[1].status").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.photos[1].view").value("ISOMETRIC"));
  }

  @Test
  void whatIsTooLargeOrHasNoScaleIsSaid() throws Exception {
    String scene = background("SINGLE_CYMBAL", 0.5, 0.86, "14");
    start(photo(cymbal));
    worker.drain();
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    accept(id, "FRONT", 1);
    studio()
        .andExpect(jsonPath("$.photos[0].status").value("ACCEPTED"))
        .andExpect(
            jsonPath("$.photos[0].noBackground")
                .value(
                    "This cymbal is too large for the chosen background. Set the background up with"
                        + " more room"));
    change(scene, "SINGLE_CYMBAL", 0.5, 0.86, "null", true);
    compose(id, "{}").andExpect(status().isAccepted());
    worker.drain();
    studio().andExpect(jsonPath("$.photos[0].result.trueToSize").value(false));
  }

  @Test
  void backgroundsAreCheckedAndStartSwitchedOff() throws Exception {
    assertCode(upload("Room", "no picture".getBytes()), 422, "media_type_unsupported");
    assertCode(upload("Room", picture(1300, 800)), 422, "background_too_small");
    upload(" ", picture(1200, 1200)).andExpect(status().isBadRequest());
    String id = id(upload("Room", picture(1250, 1250)));
    String list =
        body(
            mvc.perform(get("/api/studio/backgrounds"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].settings.name").value("Room"))
                .andExpect(jsonPath("$[0].settings.enabled").value(false))
                .andExpect(jsonPath("$[0].settings.referenceInches").doesNotExist()));
    assertThat(
            ImageIO.read(new ByteArrayInputStream(download(JsonPath.read(list, "$[0].picture"))))
                .getWidth())
        .isEqualTo(1250);
    assertCode(change(id, "SINGLE_CYMBAL", 0.1, 0.8, "18", true), 422, "placement_outside");
    assertCode(change(id, "SINGLE_CYMBAL", 0.5, 0.8, "99", true), 422, "background_scale");
    assertCode(change(cymbal, "DETAIL", 0.5, 0.8, "18", true), 404, "background_not_found");
    mvc.perform(get("/api/studio/logo")).andExpect(jsonPath("$.picture").doesNotExist());
  }

  /** Set up and switched on. */
  private String background(String profile, double centre, double size, String inches)
      throws Exception {
    String id = id(upload("Room", picture(1300, 1300)));
    change(id, profile, centre, size, inches, true).andExpect(status().isNoContent());
    return id;
  }

  private ResultActions upload(String name, byte[] picture) throws Exception {
    return mvc.perform(
        post("/api/studio/backgrounds")
            .param("name", name)
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .content(picture));
  }

  private ResultActions change(
      String id, String profile, double centre, double size, String inches, boolean enabled)
      throws Exception {
    return send(
        put("/api/studio/backgrounds/" + id),
        """
        {'name':'Room','profiles':['%s'],'views':['FRONT'],'referenceInches':%s,
         'placement':{'x':%s,'y':%s,'size':%s},'light':'LEFT','enabled':%s,
         'variation':{'across':0.01,'down':0.01,'scale':0.01,'framing':0.04,'rotation':1}}
        """
            .formatted(profile, inches, centre, centre, size, enabled));
  }

  private ResultActions logo(byte[] picture) throws Exception {
    return mvc.perform(
        put("/api/studio/logo")
            .with(csrfCookie())
            .contentType(MediaType.IMAGE_PNG)
            .content(picture));
  }

  private ResultActions compose(String id, String request) throws Exception {
    return send(post("/api/studio/photos/" + id + "/composition"), request);
  }

  private ResultActions approve(String id, int version) throws Exception {
    return send(post("/api/studio/photos/" + id + "/approval"), "{'version':" + version + "}");
  }

  private byte[] download(String link) throws Exception {
    return browser
        .send(HttpRequest.newBuilder(URI.create(link)).build(), BodyHandlers.ofByteArray())
        .body();
  }

  private static byte[] picture(int width, int height) throws Exception {
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", png);
    return png.toByteArray();
  }

  private String cymbal() throws Exception {
    return id(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
  }

  private String photo(String owner) throws Exception {
    return photo(owner, new ClassPathResource("media/plain.png").getContentAsByteArray());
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

  private ResultActions accept(String id, String view, int version) throws Exception {
    return send(
        post("/api/studio/photos/" + id + "/acceptance"),
        "{'view':'%s','version':%d}".formatted(view, version));
  }

  private ResultActions studio() throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbal + "/studio")).andExpect(status().isOk());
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
