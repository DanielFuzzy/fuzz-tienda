package com.cymbalvault.aiingestion.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.ApprovedPrice;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.QrPictures;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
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

/**
 * The "logo" of these photos is a red bar near the upper edge. The stand-in for the provider really
 * looks for it in both pictures it gets. How well a real provider reads real logos is not tested.
 */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class PhotoOrientationIT {

  private static final String TAG = "FT-0123456789ABCDEF";
  private static final int WIDTH = 480;
  private static final int HEIGHT = 360;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired AiServiceStub ai;
  @Autowired MediaIntake intake;
  @Autowired StudioPictures studio;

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
    ai.upright = PhotoOrientationIT::findTheLogo;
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
  void everyPhotoIsJudgedByItselfBeforeAnythingElseIsDoneWithIt() throws Exception {
    BufferedImage front = cymbal(Color.RED, null);
    BufferedImage back = cymbal(Color.RED, TAG);
    List<byte[]> sent =
        Stream.of(front, halfTurned(back), halfTurned(front), back).map(QrPictures::png).toList();
    List<String> photos = photos(sent);
    ai.grouping =
        """
        {"groups":[{"files":[1,2],"confidence":"HIGH","evidence":"Logo"},
          {"files":[3,4],"confidence":"HIGH","evidence":"Logo"}]}
        """;
    worker.drain();
    assertThat(ai.orientations).hasSize(4);
    files()
        .andExpect(jsonPath("$[0].orientation.status").value("AUTOMATIC"))
        .andExpect(jsonPath("$[0].orientation.turned").value(false))
        .andExpect(jsonPath("$[1].orientation.turned").value(true))
        .andExpect(jsonPath("$[2].orientation.turned").value(true))
        .andExpect(jsonPath("$[3].orientation.turned").value(false));
    assertThat(
            jdbc.queryForList(
                "select orientation_certainty || orientation_method from media.asset",
                String.class))
        .containsOnly("HIGH1");
    // The code is read in either orientation, exactly as it is.
    assertThat(intake.files(UUID.fromString(batch)))
        .extracting(MediaIntake.IntakeFile::codes)
        .containsExactly(List.of(), List.of(TAG), List.of(), List.of(TAG));

    send(post(path("/scan")), "").andExpect(status().isAccepted());
    worker.drain();
    for (String photo : photos) {
      String corrected =
          Base64.getEncoder().encodeToString(intake.read(UUID.fromString(photo)).bytes());
      assertThat(ai.requests).as("sorted").element(0).asString().contains(corrected);
      assertThat(ai.requests.subList(1, 3)).as("read").anyMatch(each -> each.contains(corrected));
    }

    register();
    // Lossless from here on, so every single pixel tells that nothing was mirrored or distorted.
    BufferedImage[] expected = {front, back, front, back};
    for (int i = 0; i < photos.size(); i++) {
      assertSame(working(photos.get(i)), expected[i]);
      assertThat(original(photos.get(i))).as("the original is untouched").isEqualTo(sent.get(i));
    }
  }

  @Test
  void whatIsNotCertainWaitsForTheOwnerWithoutStoppingAnything() throws Exception {
    BufferedImage worn = cymbal(new Color(0xC08070), null);
    BufferedImage blank = cymbal(null, null);
    List<String> photos = photos(List.of(QrPictures.png(halfTurned(worn)), QrPictures.png(blank)));
    worker.drain();
    String view =
        body(
            files()
                .andExpect(jsonPath("$[0].status").value("READY"))
                .andExpect(jsonPath("$[0].orientation.status").value("UNCERTAIN"))
                .andExpect(jsonPath("$[0].orientation.turned").value(false))
                .andExpect(jsonPath("$[1].orientation.status").value("UNCERTAIN")));

    int version = JsonPath.read(view, "$[0].version");
    orient(photos.get(0), version, true).andExpect(status().isNoContent());
    assertCode(orient(photos.get(0), version, true), 409, "stale_version");
    orient(photos.get(1), JsonPath.read(view, "$[1].version"), false)
        .andExpect(status().isNoContent());
    files()
        .andExpect(jsonPath("$[0].status").value("PROCESSING"))
        .andExpect(jsonPath("$[1].status").value("READY"))
        .andExpect(jsonPath("$[1].orientation.status").value("CONFIRMED"));
    worker.drain();
    files()
        .andExpect(jsonPath("$[0].status").value("READY"))
        .andExpect(jsonPath("$[0].orientation.status").value("CONFIRMED"))
        .andExpect(jsonPath("$[0].orientation.turned").value(true));

    ai.grouping = "{\"groups\":[{\"files\":[1,2],\"confidence\":\"HIGH\",\"evidence\":\"Logo\"}]}";
    send(post(path("/scan")), "").andExpect(status().isAccepted());
    worker.drain();
    register();
    assertSame(working(photos.get(0)), worn);
    assertSame(working(photos.get(1)), blank);
  }

  @Test
  void theOwnerOverrulesAWrongAnswerForGood() throws Exception {
    BufferedImage photo = cymbal(Color.RED, null);
    // Insists on the wrong picture.
    ai.upright =
        pictures -> {
          String found = findTheLogo(pictures);
          return found.contains("FIRST")
              ? found.replace("FIRST", "SECOND")
              : found.replace("SECOND", "FIRST");
        };
    String id = photos(List.of(QrPictures.png(photo))).getFirst();
    worker.drain();
    String view = body(files().andExpect(jsonPath("$[0].orientation.turned").value(true)));
    orient(id, JsonPath.read(view, "$[0].version"), false).andExpect(status().isNoContent());
    worker.drain();
    files()
        .andExpect(jsonPath("$[0].orientation.status").value("CONFIRMED"))
        .andExpect(jsonPath("$[0].orientation.turned").value(false));
    assertThat(ai.orientations).as("not asked again").hasSize(1);
  }

  @Test
  void aProviderThatFailsOnlyLeavesTheQuestionOpen() throws Exception {
    ai.upright = null;
    photos(
        List.of(
            QrPictures.png(cymbal(Color.RED, null)),
            Arrays.copyOf(QrPictures.png(cymbal(Color.RED, null)), 900)));
    worker.drain();
    files()
        .andExpect(jsonPath("$[0].status").value("READY"))
        .andExpect(jsonPath("$[0].orientation.status").value("UNCERTAIN"))
        .andExpect(jsonPath("$[1].status").value("FAILED"));
  }

  @Test
  void theCorrectionComesOnTopOfWhatTheCameraWrote() throws Exception {
    ai.upright = _ -> "{\"marking\":\"PAISTE\",\"picture\":\"FIRST\",\"confidence\":\"HIGH\"}";
    byte[] sideways = new ClassPathResource("media/sideways.jpg").getContentAsByteArray();
    photo("image/jpeg", "a.jpg", sideways);
    worker.drain();
    // Stored lying on its side. It is upright either way, so it stays taller than wide.
    files()
        .andExpect(jsonPath("$[0].width").value(320))
        .andExpect(jsonPath("$[0].height").value(480));
    assertThat(jdbc.queryForObject("select orientation_in_file from media.asset", Integer.class))
        .isEqualTo(6);
  }

  /** Four corners of different colours, so that turning and mirroring can be told apart. */
  private static BufferedImage cymbal(Color logo, String code) {
    BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    Graphics2D pen = image.createGraphics();
    Color[] corners = {Color.WHITE, Color.GREEN, Color.BLUE, Color.YELLOW};
    for (int i = 0; i < corners.length; i++) {
      pen.setColor(corners[i]);
      pen.fillRect(i % 2 * WIDTH / 2, i / 2 * HEIGHT / 2, WIDTH / 2, HEIGHT / 2);
    }
    if (logo != null) {
      pen.setColor(logo);
      pen.fillRect(170, 20, 140, 40);
    }
    if (code != null) {
      try {
        pen.drawImage(
            ImageIO.read(new ByteArrayInputStream(QrPictures.back(code))), 20, 100, 260, 260, null);
      } catch (java.io.IOException exception) {
        throw new java.io.UncheckedIOException(exception);
      }
    }
    pen.dispose();
    return image;
  }

  private static BufferedImage halfTurned(BufferedImage image) {
    BufferedImage turned =
        new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        turned.setRGB(image.getWidth() - 1 - x, image.getHeight() - 1 - y, image.getRGB(x, y));
      }
    }
    return turned;
  }

  /** Sure about a bright one, and in doubt about a worn one. */
  private static String findTheLogo(List<BufferedImage> pictures) {
    assertThat(pictures).hasSize(2);
    for (int i = 0; i < 2; i++) {
      Color there = new Color(pictures.get(i).getRGB(WIDTH / 2, 40));
      if (there.getRed() - there.getGreen() > 40 && there.getRed() - there.getBlue() > 40) {
        return "{\"marking\":\"PAISTE\",\"picture\":\"%s\",\"confidence\":\"%s\"}"
            .formatted(i == 0 ? "FIRST" : "SECOND", there.getGreen() < 60 ? "HIGH" : "MEDIUM");
      }
    }
    return "{\"marking\":\"\",\"picture\":\"NEITHER\",\"confidence\":\"HIGH\"}";
  }

  private static void assertSame(BufferedImage actual, BufferedImage expected) {
    assertThat(actual.getWidth()).isEqualTo(expected.getWidth());
    assertThat(actual.getHeight()).isEqualTo(expected.getHeight());
    int different = 0;
    for (int y = 0; y < expected.getHeight(); y++) {
      for (int x = 0; x < expected.getWidth(); x++) {
        different += actual.getRGB(x, y) == expected.getRGB(x, y) ? 0 : 1;
      }
    }
    assertThat(different).as("different pixels").isZero();
  }

  /** What cutting out and composing start from. */
  private BufferedImage working(String photo) throws Exception {
    return ImageIO.read(
        new ByteArrayInputStream(studio.workingPicture(UUID.fromString(photo), 2400)));
  }

  private byte[] original(String photo) throws Exception {
    String cymbal =
        jdbc.queryForObject(
            "select cymbal_id::text from media.asset where id = ?::uuid", String.class, photo);
    List<String> links =
        JsonPath.read(
            body(mvc.perform(get("/api/cymbals/" + cymbal + "/media"))),
            "$[?(@.id == '" + photo + "')].links.download");
    try (HttpClient browser = HttpClient.newHttpClient()) {
      return browser
          .send(
              HttpRequest.newBuilder(URI.create(links.getFirst())).build(),
              BodyHandlers.ofByteArray())
          .body();
    }
  }

  private void register() throws Exception {
    List<String> drafts = JsonPath.read(body(mvc.perform(get(path("")))), "$.drafts[*].id");
    assertThat(drafts).isNotEmpty();
    for (String draft : drafts) {
      ApprovedPrice.approve(
          mvc,
          draft,
          "'manufacturer':'Paiste','productLine':'2002','modelName':'Crash','type':'CRASH','diameterInches':18");
      List<String> proposals =
          JsonPath.read(body(mvc.perform(get("/api/ingestions/" + draft))), "$.proposals[*].id");
      send(
              post(path("/drafts/" + draft + "/approval")),
              "{'proposals':['%s'],'entered':{},'label':{}}"
                  .formatted(String.join("','", proposals)))
          .andExpect(status().isOk());
    }
  }

  private ResultActions files() throws Exception {
    return mvc.perform(get("/api/ingestions/" + batch + "/files")).andExpect(status().isOk());
  }

  private ResultActions orient(String photo, int version, boolean turned) throws Exception {
    return send(
        put("/api/media/" + photo + "/orientation"),
        "{'version':%d,'turned':%b}".formatted(version, turned));
  }

  private List<String> photos(List<byte[]> contents) throws Exception {
    List<String> ids = new java.util.ArrayList<>();
    for (byte[] content : contents) {
      ids.add(photo("image/png", "a.png", content));
    }
    return ids;
  }

  private String photo(String type, String name, byte[] content) throws Exception {
    String permission =
        body(
            send(
                    post(path("/files")),
                    "{'fileName':'%s','contentType':'%s','sizeBytes':%d}"
                        .formatted(name, type, content.length))
                .andExpect(status().isCreated()));
    try (HttpClient browser = HttpClient.newHttpClient()) {
      browser.send(
          HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
              .header("Content-Type", type)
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
