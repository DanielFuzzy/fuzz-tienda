package com.cymbalvault.media.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.media.api.MediaProcessingCompleted;
import com.cymbalvault.media.api.MediaProcessingFailed;
import com.cymbalvault.media.api.MediaUploaded;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import software.amazon.awssdk.services.s3.S3Client;

/** Files really travel through the S3 gateway, and libvips really converts them. */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class MediaApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;
  @Autowired OutboxWorker worker;
  @Autowired S3Client s3;
  @Autowired StudioPictures studio;

  private final HttpClient browser = HttpClient.newHttpClient();
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    String brand = id(send(post("/api/manufacturers"), "{'name':'Paiste'}"));
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'2002','name':'Crash','type':'CRASH','diameterInches':18}"
                    .formatted(brand)));
    cymbal =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
  }

  @ParameterizedTest
  @CsvSource({"sideways.jpg,image/jpeg", "sideways.heic,image/heic"})
  void pictureBecomesThreeUprightVersionsWithoutItsLocation(String file, String type)
      throws Exception {
    byte[] original = fixture(file);
    String id = upload("PHOTO", file, type, original);
    complete(id).andExpect(status().isNoContent());
    list()
        .andExpect(jsonPath("$[0].status").value("PROCESSING"))
        .andExpect(jsonPath("$[0].links.thumbnail").doesNotExist());

    worker.drain();

    String view = body(list());
    assertThat(JsonPath.<String>read(view, "$[0].status")).isEqualTo("READY");
    // Stored as 480 by 320 lying on its side, so upright it is taller than wide. Never enlarged.
    assertThat(JsonPath.<Integer>read(view, "$[0].width")).isEqualTo(320);
    assertThat(JsonPath.<Integer>read(view, "$[0].height")).isEqualTo(480);
    assertThat(JsonPath.<String>read(view, "$[0].details.takenOn")).isEqualTo("2024-05-17");
    assertThat(JsonPath.<Boolean>read(view, "$[0].cover")).isTrue();
    for (String variant : List.of("thumbnail", "standard", "detail")) {
      HttpResponse<byte[]> response = fetch(JsonPath.read(view, "$[0].links." + variant));
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.headers().firstValue("Content-Type")).contains("image/webp");
      String content = new String(response.body(), StandardCharsets.ISO_8859_1);
      assertThat(content).startsWith("RIFF").contains("WEBP").doesNotContain("Exif", "EXIF");
    }
    HttpResponse<byte[]> download = fetch(JsonPath.read(view, "$[0].links.download"));
    assertThat(download.body()).as("the original is untouched").isEqualTo(original);
    assertThat(download.headers().firstValue("Content-Disposition").orElseThrow())
        .startsWith("attachment")
        .contains(file);
    assertThat(events.stream(MediaUploaded.class)).hasSize(1);
    assertThat(events.stream(MediaProcessingCompleted.class)).hasSize(1);

    String covers = body(mvc.perform(get("/api/media/covers?cymbalIds=" + cymbal)));
    assertThat(fetch(JsonPath.read(covers, "$[0].thumbnail")).statusCode()).isEqualTo(200);
  }

  @Test
  void filesAreReachableOnlyThroughSignedLinks() throws Exception {
    String id = upload("PHOTO", "plain.png", "image/png", fixture("plain.png"));
    complete(id);
    worker.drain();
    String link = JsonPath.read(body(list()), "$[0].links.standard");
    assertThat(fetch(link.substring(0, link.indexOf('?'))).statusCode()).isEqualTo(403);
    assertThat(fetch(link.replace("standard.webp", "original.png")).statusCode()).isEqualTo(403);
  }

  @Test
  void uploadPermissionCoversExactlyTheAnnouncedFile() throws Exception {
    byte[] content = fixture("plain.png");
    String permission = body(request("PHOTO", "plain.png", "image/png", content.length));
    assertThat(send(permission, "image/png", Arrays.copyOf(content, content.length + 1)))
        .isEqualTo(403);
    assertThat(send(permission, "text/html", content)).isEqualTo(403);
    assertCode(complete(JsonPath.read(permission, "$.id")), 422, "upload_missing");
    list().andExpect(jsonPath("$").isEmpty());
    assertThat(send(permission, "image/png", content)).isEqualTo(200);
  }

  @Test
  void contentDecidesNotTheClaimedType() throws Exception {
    byte[] page = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
    String fake = upload("PHOTO", "cymbal.jpg", "image/jpeg", page);
    assertCode(complete(fake), 422, "media_type_unsupported");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from messaging.outbox where topic = 'media.optimize-picture'",
                Long.class))
        .isZero();
    assertThat(keys("temporary/" + fake)).isEmpty();

    // A wrong claim about an accepted type is corrected.
    String png = upload("PHOTO", "really-png.jpg", "image/jpeg", fixture("plain.png"));
    complete(png).andExpect(status().isNoContent());
    assertThat(keys("cymbals/" + cymbal))
        .containsExactly("cymbals/" + cymbal + "/images/" + png + "/original.png");
    assertThat(keys("temporary/" + png)).isEmpty();
  }

  @Test
  void damagedPictureFailsWithItsOriginalSafeAndCanBeRetried() throws Exception {
    byte[] cut = Arrays.copyOf(fixture("sideways.jpg"), 2_000);
    String id = upload("INSPECTION", "crack.jpg", "image/jpeg", cut);
    complete(id);
    worker.drain();
    String view =
        body(
            list()
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(
                    jsonPath("$[0].failure").value("The picture is damaged or can't be read"))
                .andExpect(jsonPath("$[0].cover").value(false)));
    assertThat(fetch(JsonPath.read(view, "$[0].links.download")).body()).isEqualTo(cut);
    assertThat(events.stream(MediaProcessingFailed.class)).hasSize(1);

    send(post("/api/media/" + id + "/retry"), "").andExpect(status().isNoContent());
    mvc.perform(get("/api/media/" + id + "/status"))
        .andExpect(jsonPath("$.status").value("PROCESSING"));
    assertCode(send(post("/api/media/" + id + "/retry"), ""), 409, "media_state_changed");
  }

  @Test
  void recordingKeepsItsOriginalAndItsCircumstances() throws Exception {
    byte[] wav = "RIFF0000WAVEfmt and some sound".getBytes(StandardCharsets.US_ASCII);
    String id = upload("RECORDING", "ride bow.wav", "audio/x-wav", wav);
    complete(id).andExpect(status().isNoContent());
    // Repeating the confirmation, as after a lost answer, changes nothing.
    complete(id).andExpect(status().isNoContent());

    String details =
        "{'version':1,'caption':'Bow','takenOn':'2026-01-02','microphone':'SM81','distance':'50 cm','room':'Studio','technique':'Stick tip'}";
    send(put("/api/media/" + id), details).andExpect(status().isNoContent());
    assertCode(send(put("/api/media/" + id), details), 409, "stale_version");
    String view =
        body(
            list()
                .andExpect(jsonPath("$[0].status").value("READY"))
                .andExpect(jsonPath("$[0].details.microphone").value("SM81")));
    HttpResponse<byte[]> played = fetch(JsonPath.read(view, "$[0].links.original"));
    assertThat(played.body()).isEqualTo(wav);
    assertThat(played.headers().firstValue("Content-Type")).contains("audio/wav");
    assertCode(send(post("/api/media/" + id + "/cover"), ""), 422, "cover_not_possible");
  }

  @Test
  void ownerChoosesTheCoverAndRemovalKeepsTheFiles() throws Exception {
    String first = upload("PHOTO", "a.png", "image/png", fixture("plain.png"));
    complete(first);
    String second = upload("PHOTO", "b.png", "image/png", fixture("plain.png"));
    complete(second);
    worker.drain();
    list().andExpect(jsonPath("$[0].cover").value(true));

    send(post("/api/media/" + second + "/cover"), "").andExpect(status().isNoContent());
    list()
        .andExpect(jsonPath("$[0].cover").value(false))
        .andExpect(jsonPath("$[1].cover").value(true));

    send(delete("/api/media/" + second), "").andExpect(status().isNoContent());
    list().andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].cover").value(true));
    assertThat(keys("cymbals/" + cymbal + "/images/" + second)).hasSize(4);
    mvc.perform(get("/api/media/" + second + "/status")).andExpect(status().isNotFound());
  }

  @Test
  void studioPictureJoinsTheCymbalAndLeavesItsSourceAlone() throws Exception {
    byte[] photo = fixture("sideways.jpg");
    String source = upload("PHOTO", "sideways.jpg", "image/jpeg", photo);
    complete(source);
    worker.drain();

    UUID sourceId = UUID.fromString(source);
    assertThat(studio.source(sourceId).orElseThrow().cymbalId()).hasToString(cymbal);
    byte[] working = studio.workingPicture(sourceId, 240);
    BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(working));
    assertThat(decoded.getWidth()).as("upright and shrunk").isEqualTo(160);
    assertThat(decoded.getHeight()).isEqualTo(240);
    assertThat(new String(working, StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "eXIf");

    byte[] png = fixture("plain.png");
    UUID made = UUID.randomUUID();
    studio.add(made, sourceId, "paiste-2002-crash-front-01.png", png);
    studio.add(made, sourceId, "paiste-2002-crash-front-01.png", png);
    worker.drain();

    String view =
        body(
            list()
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].cover").value(true))
                .andExpect(jsonPath("$[0].derivedFrom").doesNotExist())
                .andExpect(jsonPath("$[1].kind").value("STUDIO"))
                .andExpect(jsonPath("$[1].status").value("READY"))
                .andExpect(jsonPath("$[1].derivedFrom").value(source)));
    assertThat(fetch(JsonPath.read(view, "$[1].links.download")).body()).isEqualTo(png);
    assertThat(fetch(JsonPath.read(view, "$[0].links.download")).body()).isEqualTo(photo);
    assertThat(studio.source(made)).as("no studio picture of a studio picture").isEmpty();

    send(post("/api/media/" + made + "/cover"), "").andExpect(status().isNoContent());
    list().andExpect(jsonPath("$[1].cover").value(true));

    send(delete("/api/media/" + made), "").andExpect(status().isNoContent());
    studio.add(made, sourceId, "paiste-2002-crash-front-01.png", png);
    list().andExpect(jsonPath("$.length()").value(1));
  }

  @Test
  void refusesFilesThatCannotBelongToTheCollection() throws Exception {
    assertCode(request("PHOTO", "a.svg", "image/svg+xml", 10), 422, "media_type_unsupported");
    assertCode(request("PHOTO", "a.jpg", "image/jpeg", 60_000_000), 422, "media_too_large");
    assertCode(request("STUDIO", "a.png", "image/png", 10), 422, "media_type_unsupported");
    send(post("/api/cymbals/" + cymbal + "/archive"), "{'reason':'SOLD','version':0}")
        .andExpect(status().is2xxSuccessful());
    assertCode(request("PHOTO", "a.jpg", "image/jpeg", 10), 422, "cymbal_archived");
  }

  private ResultActions list() throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbal + "/media")).andExpect(status().isOk());
  }

  private String upload(String kind, String name, String type, byte[] content) throws Exception {
    String permission =
        body(request(kind, name, type, content.length).andExpect(status().isCreated()));
    String signedType = JsonPath.read(permission, "$.headers['Content-Type']");
    assertThat(send(permission, signedType, content)).isEqualTo(200);
    return JsonPath.read(permission, "$.id");
  }

  private ResultActions request(String kind, String name, String type, long size) throws Exception {
    return send(
        post("/api/cymbals/" + cymbal + "/media"),
        "{'kind':'%s','fileName':'%s','contentType':'%s','sizeBytes':%d}"
            .formatted(kind, name, type, size));
  }

  private ResultActions complete(String id) throws Exception {
    return send(post("/api/media/" + id + "/completion"), "");
  }

  private int send(String permission, String type, byte[] content) throws Exception {
    HttpRequest put =
        HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
            .header("Content-Type", type)
            .PUT(BodyPublishers.ofByteArray(content))
            .build();
    return browser.send(put, BodyHandlers.discarding()).statusCode();
  }

  private HttpResponse<byte[]> fetch(String url) throws Exception {
    return browser.send(
        HttpRequest.newBuilder(URI.create(url)).build(), BodyHandlers.ofByteArray());
  }

  private List<String> keys(String prefix) {
    return s3
        .listObjectsV2(request -> request.bucket("cymbal-vault-dev").prefix(prefix))
        .contents()
        .stream()
        .map(object -> object.key())
        .toList();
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

  private static byte[] fixture(String name) throws Exception {
    return new ClassPathResource("media/" + name).getContentAsByteArray();
  }

  private static String id(ResultActions result) throws Exception {
    return JsonPath.read(body(result.andExpect(status().isCreated())), "$.id");
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
