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
import java.util.List;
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
@WithMockUser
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
    jdbc.execute("truncate studio.photo, studio.look");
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
    look("STRAIGHT", picture(1600, 1300)).andExpect(status().isNoContent());
    look("LOGO", picture(300, 100)).andExpect(status().isNoContent());
    String source = photo(cymbal);
    start(source);
    worker.drain();
    String id = JsonPath.read(body(studio()), "$.photos[0].id");
    accept(id, "FRONT", 1).andExpect(status().isNoContent());
    studio().andExpect(jsonPath("$.photos[0].status").value("COMPOSING"));
    worker.drain();

    String view = body(studio().andExpect(jsonPath("$.photos[0].status").value("COMPOSED")));
    byte[] png = download(JsonPath.read(view, "$.photos[0].result"));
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

    look("STRAIGHT", picture(1200, 1200));
    // So large that the logo would cover it.
    look("LOGO", picture(300, 100));
    place("STRAIGHT", 0.52, 0.52, 0.96).andExpect(status().isNoContent());
    send(post("/api/studio/photos/" + id + "/composition"), "").andExpect(status().isAccepted());
    worker.drain();
    studio()
        .andExpect(jsonPath("$.photos[0].status").value("ACCEPTED"))
        .andExpect(
            jsonPath("$.photos[0].failure")
                .value("The logo would cover the cymbal. Make the cymbal smaller or move it"));
  }

  @Test
  void lookIsCheckedAndKeepsItsPlacement() throws Exception {
    assertCode(look("STRAIGHT", "no picture at all".getBytes()), 422, "media_type_unsupported");
    assertCode(look("STRAIGHT", picture(1300, 800)), 422, "background_too_small");
    assertCode(place("STRAIGHT", 0.5, 0.5, 0.8), 404, "background_not_found");
    look("LOGO", picture(300, 100));
    assertCode(place("LOGO", 0.5, 0.5, 0.8), 404, "background_not_found");
    look("STRAIGHT", picture(1200, 1200));
    assertCode(place("STRAIGHT", 0.1, 0.5, 0.8), 422, "placement_outside");
    place("STRAIGHT", 0.5, 0.45, 0.8).andExpect(status().isNoContent());
    look("STRAIGHT", picture(1250, 1250));
    String look =
        body(
            mvc.perform(get("/api/studio/look"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.part == 'STRAIGHT')].placement.y").value(0.45)));
    List<String> link = JsonPath.read(look, "$[?(@.part == 'STRAIGHT')].picture");
    assertThat(ImageIO.read(new ByteArrayInputStream(download(link.getFirst()))).getWidth())
        .isEqualTo(1200);
  }

  private ResultActions look(String part, byte[] picture) throws Exception {
    return mvc.perform(
        put("/api/studio/look/" + part)
            .with(csrfCookie())
            .contentType(MediaType.IMAGE_PNG)
            .content(picture));
  }

  private ResultActions place(String part, double x, double y, double size) throws Exception {
    return send(
        put("/api/studio/look/" + part + "/placement"),
        "{'x':%s,'y':%s,'size':%s}".formatted(x, y, size));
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
    return id(send(post("/api/cymbals"), "{'details':{'modelId':'%s'}}".formatted(model)));
  }

  private String photo(String owner) throws Exception {
    byte[] content = new ClassPathResource("media/plain.png").getContentAsByteArray();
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
