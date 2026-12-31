package com.cymbalvault.identity.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.identity.api.QrLabelAssigned;
import com.cymbalvault.identity.api.QrLabelReleased;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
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

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class QrLabelApiIT {

  private static final String TAG = "https://tags.example/t/0042?x=1";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;

  private String left;
  private String right;

  @BeforeEach
  void registerTwoCymbals() throws Exception {
    jdbc.execute("truncate identity.qr_label");
    jdbc.execute("truncate collection.manufacturer cascade");
    String brand = id(send("/api/manufacturers", "{'name':'Paiste'}"));
    String model =
        id(
            send(
                "/api/cymbal-models",
                "{'manufacturerId':'%s','productLine':'2002','name':'Crash','type':'CRASH','diameterInches':18}"
                    .formatted(brand)));
    String cymbal = "{'details':{'modelId':'" + model + "','nickname':'%s'},'sellingPrice':2000}";
    left = id(send("/api/cymbals", cymbal.formatted("Left")));
    right = id(send("/api/cymbals", cymbal.formatted("Right")));
  }

  @Test
  void generatedLabelResolvesByCodeAndByScan() throws Exception {
    String label = body(send("/api/cymbals/" + left + "/qr-label/generated", "{}"));
    String code = JsonPath.read(label, "$.publicCode");
    String payload = JsonPath.read(label, "$.payload");
    assertThat(payload).isEqualTo("http://localhost:4200/q/" + code);

    mvc.perform(get("/api/qr-codes/" + code))
        .andExpect(jsonPath("$.cymbal.id").value(left))
        .andExpect(jsonPath("$.cymbal.displayName").value("Paiste 2002 Crash 18″ (Left)"));
    send("/api/qr-labels/resolve", "{'payload':'" + payload + "'}")
        .andExpect(jsonPath("$.cymbal.id").value(left));
    assertThat(events.stream(QrLabelAssigned.class)).hasSize(1);
  }

  @Test
  void printedImageContainsThePayloadAndReprintsIdentically() throws Exception {
    String label = body(send("/api/cymbals/" + left + "/qr-label/generated", "{}"));
    String image = "/api/qr-labels/" + JsonPath.read(label, "$.id") + "/image";

    byte[] png =
        mvc.perform(get(image + ".png"))
            .andExpect(header().string("Content-Disposition", containsString("attachment")))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(decode(png)).isEqualTo(JsonPath.<String>read(label, "$.payload"));

    String svg = body(mvc.perform(get(image + ".svg")).andExpect(status().isOk()));
    assertThat(svg).startsWith("<svg").isEqualTo(body(mvc.perform(get(image + ".svg"))));
  }

  @Test
  void preprintedLabelIdentifiesOnlyOneCymbal() throws Exception {
    link(left, TAG, null)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.origin").value("PREPRINTED"))
        .andExpect(jsonPath("$.payload").value(TAG));
    link(left, TAG, null).andExpect(status().isCreated());

    assertCode(link(right, TAG, null), 409, "label_already_assigned");
    assertCode(send("/api/qr-labels/preprinted", "{'payload':'" + TAG + "'}"), 409, "label_exists");
    mvc.perform(get("/api/cymbals/" + right + "/qr-label")).andExpect(status().isNoContent());
    mvc.perform(get("/api/qr-labels")).andExpect(jsonPath("$.total").value(1));
  }

  @Test
  void replacingALabelNeedsTheFateOfTheOldOneAndIsAtomic() throws Exception {
    String old = id(link(left, TAG, null));

    assertCode(send("/api/cymbals/" + left + "/qr-label/generated", "{}"), 409, "cymbal_has_label");
    // The new code is refused after the old label was released, so everything rolls back.
    link(right, "other-tag", null).andExpect(status().isCreated());
    assertCode(link(left, "other-tag", "LOST"), 409, "label_already_assigned");
    mvc.perform(get("/api/qr-labels/" + old)).andExpect(jsonPath("$.status").value("ASSIGNED"));

    send("/api/cymbals/" + left + "/qr-label/generated", "{'previousLabel':'LOST'}")
        .andExpect(status().isCreated());
    mvc.perform(get("/api/qr-labels/" + old))
        .andExpect(jsonPath("$.status").value("LOST"))
        .andExpect(jsonPath("$.cymbal").doesNotExist());
    mvc.perform(get("/api/cymbals/" + left + "/qr-label"))
        .andExpect(jsonPath("$.origin").value("GENERATED"));
  }

  @Test
  void labelGoesThroughItsLifecycle() throws Exception {
    String label = JsonPath.read(body(send("/api/qr-labels/generated", "{'count':3}")), "$[0].id");
    String path = "/api/qr-labels/" + label;
    mvc.perform(get("/api/qr-labels?status=AVAILABLE")).andExpect(jsonPath("$.items", hasSize(3)));

    send(path + "/assign", "{'cymbalId':'" + left + "'}").andExpect(status().isNoContent());
    send(path + "/unassign", "").andExpect(status().isNoContent());
    send(path + "/lost", "").andExpect(status().isNoContent());
    assertCode(send(path + "/assign", "{'cymbalId':'" + left + "'}"), 422, "label_not_available");
    send(path + "/found", "").andExpect(status().isNoContent());
    send(path + "/retire", "").andExpect(status().isNoContent());
    assertCode(send(path + "/found", ""), 422, "label_not_lost");
    assertThat(events.stream(QrLabelReleased.class)).hasSize(1);
  }

  @Test
  void archivedCymbalKeepsItsLabelButGetsNoNewOne() throws Exception {
    link(left, TAG, null);
    for (String cymbal : new String[] {left, right}) {
      send("/api/cymbals/" + cymbal + "/archive", "{'reason':'SOLD'}");
    }

    send("/api/qr-labels/resolve", "{'payload':'" + TAG + "'}")
        .andExpect(jsonPath("$.cymbal.archived").value(true));
    assertCode(link(right, "another", null), 422, "cymbal_archived");
  }

  @Test
  void unknownAndForgedCodesAreRefused() throws Exception {
    assertCode(send("/api/qr-labels/resolve", "{'payload':'nope'}"), 404, "unknown_code");
    assertCode(mvc.perform(get("/api/qr-codes/0000000000000000")), 404, "unknown_code");
    assertCode(mvc.perform(get("/api/qr-codes/x")), 422, "invalid_public_code");
    assertCode(link(left, "http://localhost:4200/q/forged", null), 422, "unknown_vault_label");
    send("/api/qr-labels/generated", "{'count':61}").andExpect(status().isBadRequest());
    mvc.perform(
            get("/api/qr-codes/0000000000000000")
                .with(SecurityMockMvcRequestPostProcessors.anonymous()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void preprintedLabelHasNoImage() throws Exception {
    String label = id(link(left, TAG, null));
    assertCode(
        mvc.perform(get("/api/qr-labels/" + label + "/image.png")), 422, "label_not_printable");
  }

  @Test
  void simultaneousScansOfOneTagLinkOneCymbal() throws Exception {
    try (var pool = Executors.newFixedThreadPool(2)) {
      var results =
          pool.invokeAll(
              Stream.of(left, right)
                  .<Callable<Integer>>map(cymbal ->
                      () ->
                          mvc.perform(
                                  post("/api/cymbals/" + cymbal + "/qr-label/scanned")
                                      .with(csrfCookie())
                                      .with(
                                          SecurityMockMvcRequestPostProcessors.user("owner")
                                              .roles("ADMIN"))
                                      .contentType(MediaType.APPLICATION_JSON)
                                      .content("{\"payload\":\"race\"}"))
                              .andReturn()
                              .getResponse()
                              .getStatus())
                  .toList());
      assertThat(results).extracting(result -> result.get()).containsExactlyInAnyOrder(201, 409);
    }
  }

  private ResultActions link(String cymbal, String payload, String previous) throws Exception {
    String fate = previous == null ? "null" : "'" + previous + "'";
    return send(
        "/api/cymbals/" + cymbal + "/qr-label/scanned",
        "{'payload':'%s','previousLabel':%s}".formatted(payload, fate));
  }

  /** Single quotes stand for double quotes to keep the JSON readable. */
  private ResultActions send(String path, String json) throws Exception {
    return mvc.perform(
        post(path)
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

  private static String decode(byte[] png) throws Exception {
    BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
    int width = image.getWidth();
    int[] pixels = image.getRGB(0, 0, width, image.getHeight(), null, 0, width);
    var source = new RGBLuminanceSource(width, image.getHeight(), pixels);
    // The search for a code in a photo misses about one in 200 perfect images. This is no photo.
    return new QRCodeReader()
        .decode(
            new BinaryBitmap(new HybridBinarizer(source)),
            Map.of(DecodeHintType.PURE_BARCODE, true))
        .getText();
  }
}
