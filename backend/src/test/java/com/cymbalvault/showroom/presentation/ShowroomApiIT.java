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
import java.util.UUID;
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
@WithMockUser(roles = "ADMIN")
class ShowroomApiIT {

  private static final String[] DRAWERS = {
    "d0000000-0000-4000-8000-000000000001", "d0000000-0000-4000-8000-000000000002"
  };

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired CutOutServiceStub cutter;

  private final HttpClient browser = HttpClient.newHttpClient();
  private String model;
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute(
        "truncate studio.shot, studio.sight, studio.photo, studio.look, studio.background, studio.composition");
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
    place(cymbal, 1, 7);
  }

  @Test
  void showsEverythingInTheCasesForSaleOrNot() throws Exception {
    String forSale = stored(1);
    String reserved = stored(2);
    String drafted = stored(1);
    String sold = stored(2);
    String archived = stored(1);
    String elsewhere = cymbal();
    listing(forSale, "PUBLISHED");
    listing(reserved, "RESERVED");
    listing(drafted, "DRAFT");
    listing(sold, "SOLD");
    listing(elsewhere, "PUBLISHED");
    send(post("/api/cymbals/" + archived + "/archive"), "{'reason':'GIVEN_AWAY','version':0}")
        .andExpect(status().is2xxSuccessful());

    String shown = body(visit("/cymbals").andExpect(status().isOk()));
    assertThat(JsonPath.<List<String>>read(shown, "$[*].id"))
        .containsExactlyInAnyOrder(cymbal, forSale, reserved, drafted, sold);
    assertThat(availability(shown, sold)).isEqualTo("SOLD");
    // The latest is 1, and what is not shown leaves no gap.
    assertThat(JsonPath.<List<Integer>>read(shown, "$[*].recency"))
        .containsExactlyInAnyOrder(1, 2, 3, 4, 5);
    assertThat(JsonPath.<List<Integer>>read(shown, "$[?(@.id == '" + sold + "')].recency"))
        .containsExactly(1);
    assertThat(availability(shown, cymbal)).isEqualTo("IN_COLLECTION_NOT_FOR_SALE");
    assertThat(availability(shown, drafted)).isEqualTo("IN_COLLECTION_NOT_FOR_SALE");
    assertThat(availability(shown, reserved)).isEqualTo("RESERVED");
    assertThat(availability(shown, forSale)).isEqualTo("AVAILABLE_FOR_PURCHASE");
    // Every cymbal gets an approved price before it is registered. What is reserved or sold has
    // none.
    assertThat(JsonPath.<List<Object>>read(shown, "$[?(@.price != null)].id"))
        .containsExactlyInAnyOrder(forSale, cymbal, drafted);

    visit("/cymbals/" + forSale)
        .andExpect(jsonPath("$.exhibit.price.amount").value(2500))
        .andExpect(jsonPath("$.exhibit.price.currency").value("MXN"))
        // The rates of the test are far too old to say anything about today.
        .andExpect(jsonPath("$.exhibit.price.converted").isEmpty())
        .andExpect(jsonPath("$.description").value("For buyers"))
        .andExpect(jsonPath("$.offerUrl").value("https://facebook.com/item/1"));
    // Without a listing, the price that the owner approved, never that of the draft listing.
    visit("/cymbals/" + drafted)
        .andExpect(jsonPath("$.exhibit.price.amount").value(2000))
        .andExpect(jsonPath("$.exhibit.price.currency").value("MXN"))
        .andExpect(jsonPath("$.description").doesNotExist());
    visit("/cymbals/" + reserved).andExpect(jsonPath("$.exhibit.price").doesNotExist());
    visit("/cymbals/" + archived).andExpect(status().isNotFound());
    visit("/cymbals/" + elsewhere).andExpect(status().isNotFound());
    visit("/cymbals/" + sold)
        .andExpect(jsonPath("$.exhibit.price").doesNotExist())
        .andExpect(jsonPath("$.offerUrl").doesNotExist());
  }

  @Test
  void showsTheApprovedPriceAndTheDamageOfTheLatestAssessment() throws Exception {
    send(
        post("/api/cymbals/" + cymbal + "/condition-assessments"),
        "{'assessedOn':'2026-01-02','grade':'VERY_GOOD','defects':[{'type':'CRACK','description':'old-crack'}],'notes':'secret-assessment'}");
    send(
        post("/api/cymbals/" + cymbal + "/condition-assessments"),
        "{'assessedOn':'2026-02-03','grade':'GOOD','defects':[{'type':'LOGO_WEAR','description':'Scratches across the logo'},{'type':'DENT'}],'notes':'secret-later'}");

    String one =
        body(
            visit("/cymbals/" + cymbal)
                .andExpect(jsonPath("$.exhibit.price.amount").value(2000))
                .andExpect(jsonPath("$.exhibit.price.currency").value("MXN"))
                .andExpect(jsonPath("$.exhibit.grade").value("GOOD"))
                .andExpect(jsonPath("$.defects.length()").value(2))
                .andExpect(jsonPath("$.defects[0].type").value("LOGO_WEAR"))
                .andExpect(jsonPath("$.defects[0].description").value("Scratches across the logo"))
                .andExpect(jsonPath("$.defects[1].type").value("DENT"))
                .andExpect(jsonPath("$.defects[1].description").doesNotExist()));
    assertThat(one).doesNotContain("old-crack", "secret");
    // The list stays short. The damage is on the page of each cymbal.
    assertThat(body(visit("/cymbals"))).doesNotContain("Scratches", "defects");

    // A newer price that waits for the owner hides the one approved before.
    jdbc.update(
        """
        insert into pricing.suggestion (id, cymbal_id, market, suggested_at, method_version,
            inputs, evidence, reasons)
        values (gen_random_uuid(), ?::uuid, 'MEXICO', now() + interval '1 day', 1, '{}', '[]', '[]')
        """,
        cymbal);
    visit("/cymbals/" + cymbal).andExpect(jsonPath("$.exhibit.price").doesNotExist());
    visit("/cymbals").andExpect(jsonPath("$[0].price").doesNotExist());
  }

  @Test
  void tellsAdminsThePriceAndStateOfEveryCymbalAndNobodyElse() throws Exception {
    String forSale = stored(1);
    String reserved = stored(2);
    String elsewhere = cymbal();
    listing(forSale, "PUBLISHED");
    listing(reserved, "RESERVED");

    String all = body(mvc.perform(get("/api/selling-overview")).andExpect(status().isOk()));
    assertThat(JsonPath.<List<String>>read(all, "$[*].cymbalId"))
        .containsExactlyInAnyOrder(cymbal, forSale, reserved, elsewhere);
    String of = "$[?(@.cymbalId == '%s')]";
    assertThat(JsonPath.<List<String>>read(all, of.formatted(forSale) + ".availability"))
        .containsExactly("AVAILABLE_FOR_PURCHASE");
    assertThat(JsonPath.<List<Number>>read(all, of.formatted(forSale) + ".price.amount"))
        .singleElement()
        .satisfies(amount -> assertThat(amount.doubleValue()).isEqualTo(2500));
    assertThat(JsonPath.<List<Object>>read(all, of.formatted(reserved) + ".price"))
        .containsOnlyNulls();
    // Not in the cases, so visitors don't see it. The owner does.
    assertThat(JsonPath.<List<Number>>read(all, of.formatted(elsewhere) + ".price.amount"))
        .singleElement()
        .satisfies(amount -> assertThat(amount.doubleValue()).isEqualTo(2000));

    mvc.perform(get("/api/selling-overview").with(anonymous()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void showsNoDamageWhereNoneWasRecorded() throws Exception {
    visit("/cymbals/" + cymbal).andExpect(jsonPath("$.defects").isEmpty());
    send(
        post("/api/cymbals/" + cymbal + "/condition-assessments"),
        "{'assessedOn':'2026-01-02','grade':'FAIR','defects':[{'type':'CRACK','description':'A crack'}]}");
    send(
        post("/api/cymbals/" + cymbal + "/condition-assessments"),
        "{'assessedOn':'2026-03-04','grade':'EXCELLENT','defects':[]}");
    // Repaired: only the latest assessment counts.
    visit("/cymbals/" + cymbal).andExpect(jsonPath("$.defects").isEmpty());
  }

  @Test
  void neverTellsWhatIsPrivate() throws Exception {
    send(
        post("/api/cymbals/" + cymbal + "/acquisitions"),
        "{'source':'EBAY','currency':'USD','price':77123,'seller':'secret-seller','notes':'secret-deal'}");
    send(
        post("/api/cymbals/" + cymbal + "/condition-assessments"),
        "{'assessedOn':'2026-01-02','grade':'GOOD','defects':[{'type':'CRACK','description':'At the edge'}],'notes':'secret-assessment'}");
    listing(cymbal, "DRAFT");

    String all = body(visit("/cymbals"));
    String one = body(visit("/cymbals/" + cymbal));
    assertThat(all + one)
        .contains("GOOD")
        .doesNotContain("secret", "77123", DRAWERS[0], "For buyers", "amz", "\"cymbals/")
        .doesNotContainPattern("(?i)drawer|compartment|column|front_?to|placed|registeredAt");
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
            "recency",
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
            "stage",
            "sounds",
            "description",
            "offerUrl",
            "defects");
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
  void onlyWhatStandsInTheCasesIsShown() throws Exception {
    String photo = upload(cymbal, "PHOTO");
    visit("/cymbals").andExpect(jsonPath("$[0].id").value(cymbal));
    assertPicture(visit("/cymbals/" + cymbal + "/photos/" + photo));

    // Taken out, everything about it disappears at once, even for those who know the addresses.
    send(
            post("/api/cymbals/" + cymbal + "/drawer/removal"),
            "{'drawerVersion':%d,'reason':'a gig'}".formatted(version(1)))
        .andExpect(status().is2xxSuccessful());
    visit("/cymbals").andExpect(jsonPath("$").isEmpty());
    String unknown = body(visit("/cymbals/" + UUID.randomUUID()).andExpect(status().isNotFound()));
    String hidden = body(visit("/cymbals/" + cymbal).andExpect(status().isNotFound()));
    assertThat(JsonPath.<String>read(hidden, "$.detail"))
        .isEqualTo(JsonPath.read(unknown, "$.detail"));
    visit("/cymbals/" + cymbal + "/photos/" + photo).andExpect(status().isNotFound());
    visit("/cymbals/" + cymbal + "/photos/" + photo + "/small").andExpect(status().isNotFound());

    send(
            post("/api/cymbals/" + cymbal + "/drawer/return"),
            "{'drawerVersion':%d}".formatted(version(1)))
        .andExpect(status().is2xxSuccessful());
    visit("/cymbals").andExpect(jsonPath("$[0].id").value(cymbal));
  }

  @Test
  void otherStorageAndParcelsAreNotTheCases() throws Exception {
    String shelved = cymbal();
    String shelf =
        id(
            send(
                post("/api/storage/units"),
                "{'unit':{'name':'Shelf','kind':'CASE'},'stacks':[{'name':'Main','maxCymbals':3}]}"));
    String units = body(mvc.perform(get("/api/storage/units")));
    send(
            post("/api/cymbals/" + shelved + "/storage/moves"),
            "{'stackId':'%s','position':0,'unitVersion':%d}"
                .formatted(
                    JsonPath.<List<String>>read(units, "$[?(@.id=='" + shelf + "')].stacks[0].id")
                        .getFirst(),
                    JsonPath.<List<Integer>>read(units, "$[?(@.id=='" + shelf + "')].version")
                        .getFirst()))
        .andExpect(status().isNoContent());
    String parcel = cymbal();
    String purchase =
        id(send(post("/api/cymbals/" + parcel + "/acquisitions"), "{'source':'EBAY'}"));
    send(
            put("/api/acquisitions/" + purchase + "/delivery"),
            "{'shipped':true,'expectedBy':'2099-01-07'}")
        .andExpect(status().isNoContent());
    listing(parcel, "READY");
    assertThat(JsonPath.<List<String>>read(body(visit("/cymbals")), "$[*].id"))
        .containsExactly(cymbal);
  }

  @Test
  void tellsHowToReachTheShopOnlyOnceThatIsKnown() throws Exception {
    visit("/contact")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.whatsapp").doesNotExist())
        .andExpect(jsonPath("$.messenger").doesNotExist());
  }

  @Test
  void tellsNobodyInsteadOfAnIncompleteResponsibleForPersonalData() throws Exception {
    visit("/privacy")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").doesNotExist())
        .andExpect(jsonPath("$.address").doesNotExist())
        .andExpect(jsonPath("$.email").doesNotExist());
  }

  @Test
  void everyCymbalShowsItsOwnPicturesAndNoOthers() throws Exception {
    // Seen from an angle, so nothing is shown before the owner has looked at it.
    cutter.wholeCymbal(0.8);
    String photo = upload(cymbal, "PHOTO");
    String damage = upload(cymbal, "INSPECTION");
    String twin = stored(2);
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

  private String stored(int drawer) throws Exception {
    String id = cymbal();
    place(id, drawer, 3);
    return id;
  }

  private void place(String id, int drawer, int column) throws Exception {
    send(
            post("/api/cymbals/" + id + "/drawer/placement"),
            "{'drawerId':'%s','drawerVersion':%d,'compartment':%d,'frontToBack':0}"
                .formatted(DRAWERS[drawer - 1], version(drawer), column))
        .andExpect(status().is2xxSuccessful());
  }

  private Long version(int drawer) {
    return jdbc.queryForObject(
        "select version from storage.drawer where number = ?", Long.class, drawer);
  }

  private String cymbal() throws Exception {
    return id(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s','serialNumber':'secret-1','nickname':'secret-name','notes':'secret-notes','markings':'secret-marks','weightGrams':2100,'weightSource':'ESTIMATED'},'sellingPrice':2000}"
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
    worker.drain(Queue.WAITING);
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
