package com.cymbalvault.sounds.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser(username = "owner", roles = "ADMIN")
class SoundApiIT {

  private static final String CRASH = "5c000000-0000-4000-8000-000000000008";
  private static final String CLOSED = "5c000000-0000-4000-8000-000000000001";
  private static final String BELL = "5c000000-0000-4000-8000-000000000006";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;

  private final HttpClient browser = HttpClient.newHttpClient();
  private String brand;
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute("truncate sounds.recording cascade");
    jdbc.update("delete from sounds.category_use where cymbal_type = 'GONG'");
    jdbc.update("delete from sounds.category where not built_in");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate storage.placement, storage.movement");
    jdbc.execute("truncate collection.manufacturer cascade");
    brand = id(send(post("/api/manufacturers"), "{'name':'Sabian'}"));
    cymbal = cymbal("CRASH");
  }

  @Test
  void aRecordingBecomesPublicOnlyThroughTheOwner() throws Exception {
    byte[] original = file("strike.flac");
    String media = upload(cymbal, original, "audio/flac");
    profile(cymbal)
        .andExpect(jsonPath("$.readiness").value("NO_RECORDINGS"))
        .andExpect(jsonPath("$.unassigned[0].mediaId").value(media))
        .andExpect(jsonPath("$.slots.length()").value(1))
        .andExpect(jsonPath("$.slots[0].key").value("CRASH_STRIKE"));
    String recording = id(add(cymbal, media, CRASH));
    assertThat(id(add(cymbal, media, CRASH))).as("sent twice").isEqualTo(recording);
    profile(cymbal)
        .andExpect(jsonPath("$.readiness").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.slots[0].recordings[0].status").value("QUEUED"));
    worker.drain();

    String view =
        body(
            profile(cymbal)
                .andExpect(jsonPath("$.unassigned").isEmpty())
                .andExpect(jsonPath("$.slots[0].recordings.length()").value(1))
                .andExpect(jsonPath("$.slots[0].recordings[0].status").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.slots[0].recordings[0].codec").value("flac"))
                .andExpect(jsonPath("$.slots[0].recordings[0].sampleRate").value(48000))
                .andExpect(jsonPath("$.slots[0].recordings[0].bitDepth").value(24))
                .andExpect(jsonPath("$.slots[0].recordings[0].channels").value(1))
                .andExpect(jsonPath("$.slots[0].recordings[0].microphone").doesNotExist())
                .andExpect(jsonPath("$.slots[0].recordings[0].live").value(false)));
    String at = "$.slots[0].recordings[0].";
    // The strike comes after 0.6 seconds.
    assertThat(JsonPath.<Double>read(view, at + "takes[0].from")).isBetween(0.5, 0.6);
    assertThat(JsonPath.<Double>read(view, at + "takes[0].peakAfter")).isLessThanOrEqualTo(-0.98);
    assertThat(JsonPath.<Double>read(view, at + "takes[0].gainDb")).isBetween(5.0, 6.0);
    byte[] prepared = download(JsonPath.read(view, at + "takes[0].link"));
    assertThat(prepared).isNotEqualTo(original);
    assertThat(download(JsonPath.read(view, at + "original"))).as("untouched").isEqualTo(original);

    // Not a word about it to visitors before the approval.
    place(cymbal);
    visit("/cymbals/" + cymbal).andExpect(jsonPath("$.sounds").isEmpty());
    String take = JsonPath.read(view, at + "takes[0].id");
    visit("/cymbals/" + cymbal + "/sounds/" + take).andExpect(status().isNotFound());

    approve(recording, take).andExpect(status().isNoContent());
    profile(cymbal).andExpect(jsonPath("$.readiness").value("READY"));
    String shown =
        body(
            visit("/cymbals/" + cymbal)
                .andExpect(jsonPath("$.sounds.length()").value(1))
                .andExpect(jsonPath("$.sounds[0].key").value("CRASH_STRIKE"))
                .andExpect(jsonPath("$.sounds[0].label").value("Crash"))
                .andExpect(jsonPath("$.sounds[0].x").value(0.77))
                .andExpect(jsonPath("$.sounds[0].peaks.length()").value(160)));
    assertThat(JsonPath.<Map<String, Object>>read(shown, "$.sounds[0]"))
        .containsOnlyKeys("id", "key", "label", "x", "y", "seconds", "peaks");
    assertThat(shown).doesNotContain(recording, media, "strike.", "amz");
    String address = "/cymbals/" + cymbal + "/sounds/" + take;
    assertThat(
            visit(address)
                .andExpect(content().contentType("audio/mpeg"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray())
        .isEqualTo(prepared);
    // Safari plays nothing from a server that cannot send parts.
    mvc.perform(get("/api/showroom" + address).with(anonymous()).header("Range", "bytes=0-99"))
        .andExpect(status().isPartialContent())
        .andExpect(header().string("Content-Range", "bytes 0-99/" + prepared.length));

    reject(recording).andExpect(status().isNoContent());
    visit(address).andExpect(status().isNotFound());
    visit("/cymbals/" + cymbal).andExpect(jsonPath("$.sounds").isEmpty());
    profile(cymbal).andExpect(jsonPath("$.readiness").value("INCOMPLETE"));
  }

  @ParameterizedTest
  @CsvSource({
    "strike.mp3, audio/mpeg, mp3",
    "strike.webm, audio/webm;codecs=opus, opus",
    "strike.m4a, audio/mp4, aac"
  })
  void whatBrowsersRecordIsUnderstood(String name, String type, String codec) throws Exception {
    String media = upload(cymbal, file(name), type);
    add(cymbal, media, CRASH).andExpect(status().isCreated());
    worker.drain();
    String view = body(profile(cymbal));
    String at = "$.slots[0].recordings[0].";
    assertThat(JsonPath.<String>read(view, at + "status")).isEqualTo("NEEDS_REVIEW");
    assertThat(JsonPath.<String>read(view, at + "codec")).isEqualTo(codec);
    assertThat(JsonPath.<Object>read(view, at + "bitDepth")).as("nobody knows").isNull();
    assertThat(JsonPath.<Double>read(view, at + "seconds")).isBetween(4.9, 5.2);
    assertThat(JsonPath.<Double>read(view, at + "takes[0].seconds")).isBetween(2.0, 4.6);
    assertThat(JsonPath.<Double>read(view, at + "takes[0].peakAfter")).isLessThanOrEqualTo(-0.98);
  }

  /** The file comes from the pretended microphone of Chrome, which beeps once in a while. */
  @Test
  void aRecordingOfChromeIsNotCalledDamagedUnlessItIs() throws Exception {
    byte[] whole = file("browser.webm");
    prepared(cymbal, "browser.webm", "audio/webm;codecs=opus", CRASH);
    String flags = "$.slots[0].recordings[0].takes[0].flags";
    assertThat(JsonPath.<List<String>>read(body(profile(cymbal)), flags)).doesNotContain("DAMAGED");

    Arrays.fill(whole, 40_000, 46_000, (byte) 0xff);
    add(cymbal, upload(cymbal, whole, "audio/webm"), CRASH).andExpect(status().isCreated());
    worker.drain();
    assertThat(JsonPath.<List<String>>read(body(profile(cymbal)), "$..flags[*]"))
        .contains("DAMAGED");
  }

  @Test
  void aWavFileTellsItsTrueDepth() throws Exception {
    // A second of silence, then a strike that rings for two.
    byte[] samples = new byte[2 * 3 * 44_100];
    for (int i = 44_100; i < samples.length / 2; i++) {
      double time = (i - 44_100) / 44_100.0;
      short value = (short) (12_000 * Math.exp(-4 * time) * Math.sin(2 * Math.PI * 700 * time));
      samples[2 * i] = (byte) value;
      samples[2 * i + 1] = (byte) (value >> 8);
    }
    var sound =
        new AudioInputStream(
            new ByteArrayInputStream(samples),
            new AudioFormat(44_100, 16, 1, true, false),
            samples.length / 2);
    var wav = new ByteArrayOutputStream();
    AudioSystem.write(sound, AudioFileFormat.Type.WAVE, wav);
    String media = upload(cymbal, wav.toByteArray(), "audio/wav");
    add(cymbal, media, CRASH).andExpect(status().isCreated());
    worker.drain();
    String view = body(profile(cymbal));
    String at = "$.slots[0].recordings[0].";
    assertThat(JsonPath.<String>read(view, at + "status")).isEqualTo("NEEDS_REVIEW");
    assertThat(JsonPath.<Integer>read(view, at + "bitDepth")).isEqualTo(16);
    assertThat(JsonPath.<Integer>read(view, at + "sampleRate")).isEqualTo(44_100);
    assertThat(JsonPath.<Double>read(view, at + "takes[0].from")).isBetween(0.9, 1.0);
    assertThat(download(JsonPath.read(view, at + "original"))).isEqualTo(wav.toByteArray());
  }

  @Test
  void anotherVersionOrRecordingReplacesTheOldOneOnlyOnceApproved() throws Exception {
    String first = prepared(cymbal, "strike.mp3", "audio/mpeg", CRASH);
    String firstTake = take(first);
    approve(first, firstTake);
    send(
            post("/api/sounds/" + first + "/takes"),
            "{'from':0.7,'to':2.7,'version':%d}".formatted(version(first)))
        .andExpect(status().isAccepted());
    worker.drain();
    assertThat(liveTake()).isEqualTo(firstTake);
    String view =
        body(
            profile(cymbal)
                .andExpect(jsonPath("$.slots[0].recordings[0].takes.length()").value(2))
                .andExpect(jsonPath("$.slots[0].recordings[0].status").value("NEEDS_REVIEW")));
    assertThat(JsonPath.<Double>read(view, "$.slots[0].recordings[0].takes[0].seconds"))
        .isBetween(1.99, 2.01);

    String second = prepared(cymbal, "strike.webm", "audio/webm", CRASH);
    assertThat(liveTake()).isEqualTo(firstTake);
    String secondTake = take(second);
    approve(second, secondTake).andExpect(status().isNoContent());
    assertThat(liveTake()).isEqualTo(secondTake);
    assertThat(
            jdbc.queryForObject(
                "select status from sounds.recording where id = ?::uuid", String.class, first))
        .isEqualTo("SUPERSEDED");
    approve(first, firstTake).andExpect(status().isNoContent());
    assertThat(liveTake()).as("nothing was thrown away").isEqualTo(firstTake);
  }

  @Test
  void whatCannotBeReadIsExplained() throws Exception {
    byte[] broken = file("strike.webm");
    for (int i = 40; i < broken.length; i++) {
      broken[i] = 7;
    }
    add(cymbal, upload(cymbal, broken, "audio/webm"), CRASH).andExpect(status().isCreated());
    worker.drain();
    String view =
        body(
            profile(cymbal).andExpect(jsonPath("$.slots[0].recordings[0].status").value("FAILED")));
    assertThat(JsonPath.<String>read(view, "$.slots[0].recordings[0].failure")).isNotBlank();
    profile(cymbal).andExpect(jsonPath("$.readiness").value("INCOMPLETE"));
  }

  @Test
  void theOwnerPlacesWhereOneCymbalIsStruck() throws Exception {
    String hats = cymbal("HI_HAT");
    String view = body(profile(hats));
    List<Double> usual = JsonPath.read(view, "$.slots[*].y");
    assertThat(usual.stream().filter(java.util.Objects::nonNull).distinct()).hasSize(3);
    prepared(hats, "strike.mp3", "audio/mpeg", CLOSED);
    String recording = JsonPath.read(body(profile(hats)), "$.slots[0].recordings[0].id");
    approve(recording, take(recording)).andExpect(status().isNoContent());
    place(hats);

    String points = "/api/cymbals/" + hats + "/strike-points";
    String moved = "{'points':[{'categoryId':'%s','x':0.25,'y':0.4}]}".formatted(CLOSED);
    send(put(points), moved).andExpect(status().isNoContent());
    profile(hats)
        .andExpect(jsonPath("$.slots[0].x").value(0.25))
        .andExpect(jsonPath("$.slots[0].placed").value(true))
        .andExpect(jsonPath("$.slots[1].placed").value(false));
    visit("/cymbals/" + hats)
        .andExpect(jsonPath("$.sounds[0].x").value(0.25))
        .andExpect(jsonPath("$.sounds[0].y").value(0.4));

    // A crash has no such sound, nobody else may do this, and nothing lies beside the cymbal.
    assertCode(
        send(put("/api/cymbals/" + cymbal + "/strike-points"), moved),
        422,
        "category_not_for_type");
    assertCode(send(put(points), moved.replace("0.25", "1.25")), 422, "strike_point_invalid");
    mvc.perform(
            put(points)
                .with(anonymous())
                .with(csrfCookie())
                .contentType("application/json")
                .content(moved.replace('\'', '"')))
        .andExpect(status().isUnauthorized());

    send(put(points), "{'points':[]}").andExpect(status().isNoContent());
    assertThat(JsonPath.<List<Double>>read(body(profile(hats)), "$.slots[*].y")).isEqualTo(usual);
  }

  @Test
  void recordingsBelongToOneCymbalAndItsType() throws Exception {
    String twin = cymbal("HI_HAT");
    String media = upload(cymbal, file("strike.mp3"), "audio/mpeg");
    assertCode(add(twin, media, CLOSED), 404, "media_not_found");
    assertCode(add(cymbal, media, BELL), 422, "category_not_for_type");
    add(cymbal, media, CRASH);
    mvc.perform(get("/api/sounds"))
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[?(@.type == 'CRASH')].readiness").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$[?(@.type == 'HI_HAT')].readiness").value("NO_RECORDINGS"))
        .andExpect(jsonPath("$[?(@.type == 'HI_HAT')].required").value(3));

    // A removed file takes its sound along.
    mvc.perform(delete("/api/media/" + media).with(csrfCookie()));
    worker.drain();
    mvc.perform(get("/api/sounds"))
        .andExpect(jsonPath("$[?(@.type == 'CRASH')].readiness").value("NO_RECORDINGS"));
  }

  @Test
  void theOwnerSaysHowItWasRecorded() throws Exception {
    String recording = prepared(cymbal, "strike.mp3", "audio/mpeg", CRASH);
    send(
            put("/api/sounds/" + recording + "/details"),
            "{'categoryId':'%s','microphone':'NT1','notes':'Close','version':%d}"
                .formatted(CRASH, version(recording)))
        .andExpect(status().isNoContent());
    profile(cymbal)
        .andExpect(jsonPath("$.slots[0].recordings[0].microphone").value("NT1"))
        .andExpect(jsonPath("$.slots[0].recordings[0].audioInterface").doesNotExist())
        .andExpect(jsonPath("$.slots[0].recordings[0].captureMethod").value("UPLOAD"));
    assertCode(
        send(post("/api/sounds/" + recording + "/rejection"), "{'version':0}"),
        409,
        "stale_version");
  }

  @Test
  void categoriesCanBeAddedAndAssigned() throws Exception {
    String gong = cymbal("GONG");
    String soft = id(send(post("/api/sound-categories"), "{'label':'Soft mallet'}"));
    assertCode(
        send(post("/api/sound-categories"), "{'label':'soft mallet'}"), 409, "category_exists");
    send(
            put("/api/sound-categories/types/GONG"),
            "{'uses':[{'categoryId':'%s','required':true,'active':true,'x':0.5,'y':0.6}]}"
                .formatted(soft))
        .andExpect(status().isNoContent());
    profile(gong).andExpect(jsonPath("$.slots[0].label").value("Soft mallet"));
    assertCode(
        send(put("/api/sound-categories/types/TUBA"), "{'uses':[]}"), 404, "cymbal_type_not_found");
    mvc.perform(get("/api/sound-categories"))
        .andExpect(jsonPath("$.categories.length()").value(11));
  }

  @Test
  void onlyTheOwnerGetsHere() throws Exception {
    for (String address :
        List.of("/api/sounds", "/api/sound-categories", "/api/cymbals/" + cymbal + "/sounds")) {
      mvc.perform(get(address).with(anonymous())).andExpect(status().isUnauthorized());
    }
    for (String address :
        List.of(
            "/api/cymbals/" + cymbal + "/sounds",
            "/api/sounds/" + cymbal + "/approval",
            "/api/sounds/" + cymbal + "/takes",
            "/api/sound-categories",
            "/api/showroom/cymbals/" + cymbal + "/sounds")) {
      mvc.perform(
              post(address)
                  .with(anonymous())
                  .with(csrfCookie())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isUnauthorized());
    }
  }

  private String prepared(String owner, String name, String type, String category)
      throws Exception {
    String recording = id(add(owner, upload(owner, file(name), type), category));
    worker.drain();
    return recording;
  }

  private String take(String recording) {
    return jdbc.queryForObject(
        "select id::text from sounds.take where recording_id = ?::uuid order by number desc limit 1",
        String.class,
        recording);
  }

  private String liveTake() throws Exception {
    return jdbc.queryForObject(
        "select approved_take::text from sounds.recording where approved_take is not null",
        String.class);
  }

  private long version(String recording) {
    return jdbc.queryForObject(
        "select version from sounds.recording where id = ?::uuid", Long.class, recording);
  }

  private ResultActions approve(String recording, String take) throws Exception {
    return send(
        post("/api/sounds/" + recording + "/approval"),
        "{'takeId':'%s','version':%d}".formatted(take, version(recording)));
  }

  private ResultActions reject(String recording) throws Exception {
    return send(
        post("/api/sounds/" + recording + "/rejection"),
        "{'version':%d}".formatted(version(recording)));
  }

  private ResultActions add(String owner, String media, String category) throws Exception {
    return send(
        post("/api/cymbals/" + owner + "/sounds"),
        "{'mediaId':'%s','categoryId':'%s','captureMethod':'UPLOAD'}".formatted(media, category));
  }

  private ResultActions profile(String owner) throws Exception {
    return mvc.perform(get("/api/cymbals/" + owner + "/sounds")).andExpect(status().isOk());
  }

  private ResultActions visit(String path) throws Exception {
    return mvc.perform(get("/api/showroom" + path).with(anonymous()));
  }

  private String cymbal(String type) throws Exception {
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'B8','name':'%s','type':'%s','diameterInches':16}"
                    .formatted(brand, type, type)));
    return id(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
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

  private static byte[] file(String name) throws Exception {
    return new ClassPathResource("sounds/" + name).getContentAsByteArray();
  }

  private String upload(String owner, byte[] content, String type) throws Exception {
    String permission =
        body(
            send(
                post("/api/cymbals/" + owner + "/media"),
                "{'kind':'RECORDING','fileName':'strike','contentType':'%s','sizeBytes':%d}"
                    .formatted(type, content.length)));
    browser.send(
        HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
            .header("Content-Type", type.split(";")[0])
            .PUT(BodyPublishers.ofByteArray(content))
            .build(),
        BodyHandlers.discarding());
    String id = JsonPath.read(permission, "$.id");
    send(post("/api/media/" + id + "/completion"), "").andExpect(status().isNoContent());
    return id;
  }

  private byte[] download(String link) throws Exception {
    return browser
        .send(HttpRequest.newBuilder(URI.create(link)).build(), BodyHandlers.ofByteArray())
        .body();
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
