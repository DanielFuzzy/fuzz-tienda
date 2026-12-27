package com.cymbalvault.showroom.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.CutOutServiceStub;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.application.OutboxHandler.Queue;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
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

/** The owner sets things up, and visitors without a session look at the result. */
@IntegrationTest
@WithMockUser
class ShowroomApiIT {

  private static final String DRAWER = "d0000000-0000-4000-8000-000000000001";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired CutOutServiceStub cutter;

  private final HttpClient browser = HttpClient.newHttpClient();
  private String model;
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute("truncate studio.photo, studio.look");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate sales.listing cascade");
    jdbc.execute("truncate acquisition.record, currency.setting cascade");
    jdbc.execute("truncate storage.placement, storage.movement");
    jdbc.execute("truncate collection.manufacturer cascade");
    cutter.reset();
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
  void showsEverythingInTheCollectionForSaleOrNot() throws Exception {
    String forSale = cymbal();
    String reserved = cymbal();
    String drafted = cymbal();
    String sold = cymbal();
    String archived = cymbal();
    listing(forSale, "PUBLISHED");
    listing(reserved, "RESERVED");
    listing(drafted, "DRAFT");
    listing(sold, "SOLD");
    send(post("/api/cymbals/" + archived + "/archive"), "{'reason':'GIVEN_AWAY','version':0}")
        .andExpect(status().is2xxSuccessful());

    String shown = body(visit("/cymbals").andExpect(status().isOk()));
    assertThat(JsonPath.<List<String>>read(shown, "$[*].id"))
        .containsExactlyInAnyOrder(cymbal, forSale, reserved, drafted);
    assertThat(availability(shown, cymbal)).isEqualTo("IN_COLLECTION_NOT_FOR_SALE");
    assertThat(availability(shown, drafted)).isEqualTo("IN_COLLECTION_NOT_FOR_SALE");
    assertThat(availability(shown, reserved)).isEqualTo("RESERVED");
    assertThat(availability(shown, forSale)).isEqualTo("AVAILABLE_FOR_PURCHASE");
    assertThat(JsonPath.<List<Object>>read(shown, "$[?(@.price != null)].id"))
        .containsExactly(forSale);

    visit("/cymbals/" + forSale)
        .andExpect(jsonPath("$.exhibit.price.amount").value(2500))
        .andExpect(jsonPath("$.description").value("For buyers"))
        .andExpect(jsonPath("$.offerUrl").value("https://facebook.com/item/1"));
    visit("/cymbals/" + drafted)
        .andExpect(jsonPath("$.exhibit.price").doesNotExist())
        .andExpect(jsonPath("$.description").doesNotExist());
    visit("/cymbals/" + archived).andExpect(status().isNotFound());
    visit("/cymbals/" + sold).andExpect(status().isNotFound());
  }

  @Test
  void neverTellsWhatIsPrivate() throws Exception {
    send(
        post("/api/cymbals/" + cymbal + "/acquisitions"),
        "{'source':'EBAY','currency':'USD','price':77123,'seller':'secret-seller','notes':'secret-deal'}");
    send(
            post("/api/cymbals/" + cymbal + "/drawer/placement"),
            "{'drawerId':'%s','drawerVersion':%d,'compartment':7,'frontToBack':0}"
                .formatted(
                    DRAWER,
                    jdbc.queryForObject(
                        "select version from storage.drawer where number = 1", Long.class)))
        .andExpect(status().is2xxSuccessful());
    send(
        post("/api/cymbals/" + cymbal + "/condition-assessments"),
        "{'assessedOn':'2026-01-02','grade':'GOOD','defects':[{'type':'CRACK','description':'secret-crack'}],'notes':'secret-assessment'}");
    listing(cymbal, "DRAFT");

    String all = body(visit("/cymbals"));
    String one = body(visit("/cymbals/" + cymbal));
    assertThat(all + one)
        .contains("GOOD")
        .doesNotContain("secret", "77123", DRAWER, "For buyers", "amz", "\"cymbals/");
    // A new field has to be added here, and so be looked at.
    assertThat(JsonPath.<Map<String, Object>>read(all, "$[0]"))
        .containsOnlyKeys(
            "id",
            "manufacturer",
            "productLine",
            "model",
            "type",
            "diameterInches",
            "grade",
            "availability",
            "price",
            "onItsWay",
            "expectedBy",
            "cutOut",
            "photo");
    assertThat(JsonPath.<Map<String, Object>>read(one, "$"))
        .containsOnlyKeys(
            "exhibit",
            "alloy",
            "weightGrams",
            "productionYear",
            "finish",
            "backCutOut",
            "photos",
            "description",
            "offerUrl");
    // The weight in the test data is only an estimate.
    visit("/cymbals/" + cymbal).andExpect(jsonPath("$.weightGrams").doesNotExist());
  }

  @Test
  void visitorsCanOnlyLook() throws Exception {
    for (String address :
        List.of(
            "/api/storage/drawers",
            "/api/cymbals",
            "/api/cymbals/" + cymbal,
            "/api/listings",
            "/api/studio/faces?cymbalIds=" + cymbal)) {
      mvc.perform(get(address).with(anonymous())).andExpect(status().isUnauthorized());
    }
    for (var request :
        List.of(
            post("/api/showroom/cymbals"),
            put("/api/showroom/cymbals/" + cymbal),
            delete("/api/showroom/cymbals/" + cymbal))) {
      mvc.perform(request.with(anonymous()).with(csrfCookie()))
          .andExpect(status().isUnauthorized());
    }
  }

  @Test
  void aCymbalOnItsWayJoinsOnceItIsOffered() throws Exception {
    String purchase =
        id(send(post("/api/cymbals/" + cymbal + "/acquisitions"), "{'source':'EBAY'}"));
    send(
            put("/api/acquisitions/" + purchase + "/delivery"),
            "{'shipped':true,'expectedBy':'2099-01-07','trackingNumber':'JD-SECRET'}")
        .andExpect(status().isNoContent());
    visit("/cymbals").andExpect(jsonPath("$").isEmpty());

    listing(cymbal, "READY");
    assertThat(
            body(
                visit("/cymbals")
                    .andExpect(jsonPath("$[0].onItsWay").value(true))
                    .andExpect(jsonPath("$[0].expectedBy").value("2099-01-07"))))
        .doesNotContain("JD-SECRET");
  }

  @Test
  void everyCymbalShowsItsOwnPicturesAndNoOthers() throws Exception {
    String photo = upload(cymbal, "PHOTO");
    String damage = upload(cymbal, "INSPECTION");
    String twin = cymbal();
    String twinPhoto = upload(twin, "PHOTO");

    visit("/cymbals/" + cymbal)
        .andExpect(jsonPath("$.exhibit.photo").value(photo))
        .andExpect(jsonPath("$.exhibit.cutOut").value(false))
        .andExpect(jsonPath("$.photos.length()").value(1));
    String pictures = "/cymbals/" + cymbal + "/photos/";
    assertPicture(visit(pictures + photo));
    assertPicture(visit(pictures + photo + "/small"));
    visit(pictures + damage).andExpect(status().isNotFound());
    visit(pictures + twinPhoto).andExpect(status().isNotFound());
    visit("/cymbals/" + cymbal + "/front").andExpect(status().isNotFound());

    send(post("/api/cymbals/" + cymbal + "/studio"), "{'mediaIds':['" + photo + "']}");
    worker.drain();
    String work =
        JsonPath.read(
            body(mvc.perform(get("/api/cymbals/" + cymbal + "/studio"))), "$.photos[0].id");
    String faces = "/api/studio/faces?cymbalIds=" + cymbal + "," + twin;
    mvc.perform(get(faces)).andExpect(jsonPath("$").isEmpty());
    send(post("/api/studio/photos/" + work + "/acceptance"), "{'view':'FRONT','version':1}")
        .andExpect(status().isNoContent());
    worker.drain();

    String known =
        body(
            mvc.perform(get(faces))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].cymbalId").value(cymbal))
                .andExpect(jsonPath("$[0].back").doesNotExist()));
    var face =
        browser.send(
            HttpRequest.newBuilder(URI.create(JsonPath.read(known, "$[0].front"))).build(),
            BodyHandlers.ofByteArray());
    assertThat(new String(face.body(), 8, 4, StandardCharsets.US_ASCII)).isEqualTo("WEBP");
    visit("/cymbals/" + cymbal)
        .andExpect(jsonPath("$.exhibit.cutOut").value(true))
        .andExpect(jsonPath("$.backCutOut").value(false));
    assertPicture(visit("/cymbals/" + cymbal + "/front"));
    visit("/cymbals/" + cymbal + "/back").andExpect(status().isNotFound());
    visit("/cymbals/" + twin + "/front").andExpect(status().isNotFound());

    // Without its source, a face is gone too.
    send(delete("/api/media/" + photo), "").andExpect(status().isNoContent());
    visit("/cymbals/" + cymbal + "/front").andExpect(status().isNotFound());
  }

  private static void assertPicture(ResultActions result) throws Exception {
    byte[] content =
        result
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "image/webp"))
            .andExpect(header().string("Cache-Control", "max-age=600, public"))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(new String(content, 8, 4, StandardCharsets.US_ASCII)).isEqualTo("WEBP");
  }

  private static String availability(String json, String id) {
    return JsonPath.<List<String>>read(json, "$[?(@.id == '" + id + "')].availability").getFirst();
  }

  private ResultActions visit(String path) throws Exception {
    return mvc.perform(get("/api/showroom" + path).with(anonymous()));
  }

  /** The way there is tested with the sales. Here only the state matters. */
  private void listing(String owner, String status) {
    jdbc.update(
        """
        insert into sales.listing (id, cymbal_id, marketplace, provider, status, title, description,
            price, currency, category, condition, url, created_at, updated_at, version)
        values (gen_random_uuid(), ?::uuid, 'FACEBOOK', 'ZAPLISTER', ?, 'Ride', 'For buyers', 2500,
            'MXN', 'Music', 'GOOD', 'https://facebook.com/item/1', now(), now(), 0)
        """,
        owner,
        status);
  }

  private String cymbal() throws Exception {
    return id(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s','serialNumber':'secret-1','nickname':'secret-name','notes':'secret-notes','markings':'secret-marks','weightGrams':2100,'weightSource':'ESTIMATED'}}"
                .formatted(model)));
  }

  private String upload(String owner, String kind) throws Exception {
    byte[] content = new ClassPathResource("media/plain.png").getContentAsByteArray();
    String permission =
        body(
            send(
                post("/api/cymbals/" + owner + "/media"),
                "{'kind':'%s','fileName':'ride.png','contentType':'image/png','sizeBytes':%d}"
                    .formatted(kind, content.length)));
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

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String id(ResultActions result) throws Exception {
    return JsonPath.read(body(result.andExpect(status().isCreated())), "$.id");
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
