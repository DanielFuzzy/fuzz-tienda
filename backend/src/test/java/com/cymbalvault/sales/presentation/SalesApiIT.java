package com.cymbalvault.sales.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;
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
@WithMockUser(roles = "ADMIN")
class SalesApiIT {

  private static final String SETUP =
      """
      {'location':'Monterrey','category':'Musical Instruments','photoFolder':'/Users/ana/Zap',
       'template':{'separator':',','columns':[
         {'name':'Title','field':'TITLE'},{'name':'Price','field':'PRICE'},
         {'name':'Category','field':'CATEGORY'},{'name':'Condition','field':'CONDITION'},
         {'name':'Photos','field':'PHOTO_FOLDER'},{'name':'Other','field':null}]}}
      """;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;

  private final HttpClient browser = HttpClient.newHttpClient();
  private String cymbal;

  @BeforeEach
  void setUpACymbal() throws Exception {
    jdbc.execute("truncate sales.listing, sales.sale cascade");
    jdbc.execute("truncate acquisition.record, currency.setting cascade");
    jdbc.execute("truncate sales.setup, sales.template_column");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    String brand = id(send(post("/api/manufacturers"), "{'name':'Meinl'}"));
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'HCS','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)));
    cymbal =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s','serialNumber':'SECRET-1','notes':'private'},'sellingPrice':2000}"
                    .formatted(model)));
  }

  @Test
  void aCymbalIsListedExportedAndSold() throws Exception {
    send(
            post("/api/cymbals/" + cymbal + "/condition-assessments"),
            "{'assessedOn':'2026-01-02','grade':'EXCELLENT','defects':[{'type':'SCRATCH','description':'near the bell'}]}")
        .andExpect(status().isCreated());
    String photo = photo();
    send(put("/api/sales/setup"), SETUP).andExpect(status().isNoContent());

    String listing = id(start());
    String view =
        body(
            detail(listing)
                .andExpect(jsonPath("$.listing.status").value("DRAFT"))
                .andExpect(jsonPath("$.listing.content.title").value("Meinl HCS Ride 20\""))
                .andExpect(jsonPath("$.listing.content.condition").value("GOOD"))
                .andExpect(jsonPath("$.listing.content.location").value("Monterrey"))
                .andExpect(jsonPath("$.listing.content.photos[0]").value(photo))
                .andExpect(jsonPath("$.listing.content.price").doesNotExist())
                .andExpect(jsonPath("$.condition.damage[0].type").value("SCRATCH")));
    assertThat(view).contains("near the bell").doesNotContain("SECRET-1", "private");

    assertCode(start(), 409, "listing_exists");
    assertCode(approve(listing, 0), 422, "price_missing");
    edit(listing, 0, photo).andExpect(status().isNoContent());
    assertCode(edit(listing, 0, photo), 409, "stale_version");
    assertCode(export(listing), 422, "listing_not_approved");
    approve(listing, 1).andExpect(status().isNoContent());

    Map<String, byte[]> files =
        unzip(
            export(listing)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    String csv = new String(files.get("listings.csv"), StandardCharsets.UTF_8);
    assertThat(csv)
        .startsWith("Title,Price,Category,Condition,Photos,Other\r\nMy ride,1500,Musical")
        .contains("/Users/ana/Zap/cymbal-vault-", "/images/" + listing + ",");
    byte[] picture = files.get("images/" + listing + "/image-01.jpg");
    assertThat(picture).startsWith(0xFF, 0xD8, 0xFF);

    detail(listing)
        .andExpect(jsonPath("$.listing.status").value("EXPORTED"))
        .andExpect(jsonPath("$.listing.publishedAt").doesNotExist());
    report(listing, 3, "PUBLISHED", "https://www.facebook.com/marketplace/item/1")
        .andExpect(status().isNoContent());
    report(listing, 4, "SOLD", null).andExpect(status().isNoContent());
    detail(listing)
        .andExpect(jsonPath("$.listing.url").value("https://www.facebook.com/marketplace/item/1"))
        .andExpect(jsonPath("$.history.length()").value(5));
    start().andExpect(status().isCreated());
    mvc.perform(get("/api/listings")).andExpect(jsonPath("$.length()").value(2));
  }

  @Test
  void whatItWasReallySoldForIsKeptBesideEveryPriceThatWasAsked() throws Exception {
    String photo = photo();
    send(put("/api/sales/setup"), SETUP).andExpect(status().isNoContent());
    String listing = id(start());
    edit(listing, 0, photo).andExpect(status().isNoContent());
    assertCode(reprice(listing, 1, "1300"), 409, "listing_state_changed");
    approve(listing, 1).andExpect(status().isNoContent());
    export(listing).andExpect(status().isOk());
    report(listing, 3, "PUBLISHED", null).andExpect(status().isNoContent());
    reprice(listing, 4, "1300").andExpect(status().isNoContent());
    assertCode(reprice(listing, 4, "1200"), 409, "stale_version");
    sales()
        .andExpect(jsonPath("$.sales").isEmpty())
        .andExpect(jsonPath("$.openListing").value(true))
        .andExpect(jsonPath("$.asked.length()").value(3))
        .andExpect(jsonPath("$.asked[0].price.amount").value(1300))
        .andExpect(jsonPath("$.asked[2].approved").value(false));

    String sale = "{'soldOn':'2026-01-10','price':1150.5,'currency':'MXN','fees':50}";
    String id = id(send(post("/api/cymbals/" + cymbal + "/sales"), sale));
    assertCode(send(post("/api/cymbals/" + cymbal + "/sales"), sale), 409, "sale_exists");
    detail(listing)
        .andExpect(jsonPath("$.listing.status").value("SOLD"))
        .andExpect(jsonPath("$.listing.soldFor.amount").value(1150.5));
    sales()
        .andExpect(jsonPath("$.openListing").value(false))
        .andExpect(jsonPath("$.sales[0].asked.amount").value(1300))
        .andExpect(jsonPath("$.sales[0].received").value(1100.5))
        .andExpect(jsonPath("$.sales[0].costsKnown").value(false));

    String corrected =
        "{'version':%d,'soldOn':'2026-01-11','price':1150,'currency':'MXN','fees':50,'shipping':0,'otherCosts':0}";
    send(put("/api/sales/" + id), corrected.formatted(0)).andExpect(status().isNoContent());
    assertCode(send(put("/api/sales/" + id), corrected.formatted(0)), 409, "stale_version");
    sales()
        .andExpect(jsonPath("$.sales[0].details.soldOn").value("2026-01-11"))
        .andExpect(jsonPath("$.sales[0].received").value(1100))
        .andExpect(jsonPath("$.sales[0].costsKnown").value(true));
    send(delete("/api/sales/" + id + "?version=1"), "").andExpect(status().isNoContent());
    assertCode(send(delete("/api/sales/" + id + "?version=2"), ""), 404, "sale_not_found");
    detail(listing)
        .andExpect(jsonPath("$.listing.status").value("SOLD"))
        .andExpect(jsonPath("$.listing.soldFor").doesNotExist());
    // Reported as sold, but the amount is missing: it is added to the same listing.
    send(post("/api/cymbals/" + cymbal + "/sales"), sale).andExpect(status().isCreated());
    detail(listing).andExpect(jsonPath("$.listing.soldFor.amount").value(1150.5));
  }

  @Test
  void aSaleNeedsNoListingAndCanBeOldButNotInTheFuture() throws Exception {
    String draft = id(start());
    send(post("/api/cymbals/" + cymbal + "/archive"), "{'reason':'SOLD'}");
    String url = "/api/cymbals/" + cymbal + "/sales";
    send(post(url), "{'soldOn':'2099-01-01','price':10,'currency':'USD'}")
        .andExpect(status().isBadRequest());
    assertCode(
        send(post(url), "{'soldOn':'2020-05-01','price':0,'currency':'USD'}"), 422, "price_zero");
    send(post(url), "{'soldOn':'2020-05-01','price':10,'currency':'USD'}")
        .andExpect(status().isCreated());
    detail(draft).andExpect(jsonPath("$.listing.status").value("REMOVED"));
    sales()
        .andExpect(jsonPath("$.sales[0].listingId").doesNotExist())
        .andExpect(jsonPath("$.sales[0].asked").doesNotExist());
    mvc.perform(get(url).with(anonymous())).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/cymbals/" + java.util.UUID.randomUUID() + "/sales"))
        .andExpect(status().isNotFound());
  }

  private ResultActions sales() throws Exception {
    return mvc.perform(get("/api/cymbals/" + cymbal + "/sales")).andExpect(status().isOk());
  }

  private ResultActions reprice(String listing, int version, String price) throws Exception {
    return send(
        put("/api/listings/" + listing + "/price"),
        "{'version':%d,'price':%s,'currency':'MXN'}".formatted(version, price));
  }

  @Test
  void exportingNeedsTheSetupAndUsablePhotos() throws Exception {
    String photo = photo();
    String listing = id(start());
    edit(listing, 0, photo).andExpect(status().isNoContent());
    approve(listing, 1).andExpect(status().isNoContent());
    assertCode(export(listing), 422, "selling_not_set_up");

    send(put("/api/sales/setup"), SETUP).andExpect(status().isNoContent());
    jdbc.update("update media.asset set removed_at = now()");
    assertCode(export(listing), 422, "photo_not_usable");
    detail(listing).andExpect(jsonPath("$.listing.status").value("READY"));
    assertCode(edit(listing, 2, photo), 422, "photo_not_usable");
  }

  @Test
  void onlyAMeasuredWeightIsToldToBuyers() throws Exception {
    String weight = "/api/cymbals/" + cymbal + "/weight";
    send(put(weight), "{'weightGrams':2345,'weightSource':'ESTIMATED'}")
        .andExpect(status().isNoContent());
    String listing = id(start());
    assertThat(body(detail(listing))).doesNotContain("2345");
    report(listing, 0, "REMOVED", null).andExpect(status().isNoContent());

    send(put(weight), "{'weightGrams':2345,'weightSource':'MEASURED'}")
        .andExpect(status().isNoContent());
    assertThat(body(detail(id(start())))).contains("2345 g");
  }

  @Test
  void archivedCymbalsAreNotOffered() throws Exception {
    String listing = id(start());
    send(post("/api/cymbals/" + cymbal + "/archive"), "{'reason':'SOLD'}");
    assertCode(approve(listing, 0), 422, "cymbal_archived");
    report(listing, 0, "REMOVED", null).andExpect(status().isNoContent());
    assertCode(start(), 422, "cymbal_archived");
  }

  @Test
  void theTemplateIsReadButOnlySavedByTheOwner() throws Exception {
    mvc.perform(
            post("/api/sales/setup/template")
                .with(csrfCookie())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .content("title,photo_urls"))
        .andExpect(jsonPath("$.columns[0].field").value("TITLE"))
        .andExpect(jsonPath("$.columns[1].name").value("photo_urls"))
        .andExpect(jsonPath("$.columns[1].field").doesNotExist());
    mvc.perform(get("/api/sales/setup")).andExpect(jsonPath("$.template").doesNotExist());
    send(put("/api/sales/setup"), SETUP).andExpect(status().isNoContent());
    mvc.perform(get("/api/sales/setup"))
        .andExpect(jsonPath("$.template.columns.length()").value(6))
        .andExpect(jsonPath("$.photoFolder").value("/Users/ana/Zap"));
  }

  @Test
  void theCostAndTheUsualMarginAreThereToSuggestAPrice() throws Exception {
    send(put("/api/sales/setup"), "{'marginPercent':30}").andExpect(status().isNoContent());
    send(put("/api/currencies/reporting"), "{'currency':'MXN'}");
    send(
        post("/api/cymbals/" + cymbal + "/acquisitions"),
        "{'source':'EBAY','currency':'MXN','price':1000,'shipping':200}");
    String listing = id(start());
    detail(listing)
        .andExpect(jsonPath("$.cost.amount").value(1200))
        .andExpect(jsonPath("$.marginPercent").value(30))
        .andExpect(jsonPath("$.listing.content.price").doesNotExist());
    assertCode(send(put("/api/sales/setup"), "{'marginPercent':-1}"), 422, "margin_invalid");
  }

  @Test
  void thePriceIsAlsoShownInTheCurrencyTheOwnerLooksAt() throws Exception {
    jdbc.update(
        """
        insert into currency.rate (from_currency, to_currency, asked_for, rate, rate_date, source)
        select 'GBP', 'CHF', current_date + n, 1.1, current_date, 'test'
        from generate_series(-1, 1) n on conflict do nothing
        """);
    send(put("/api/currencies/reporting"), "{'currency':'CHF'}");
    String listing = id(start());
    send(
            put("/api/listings/" + listing),
            "{'version':0,'title':'Ride','price':200,'currency':'GBP','photos':[]}")
        .andExpect(status().isNoContent());
    detail(listing)
        .andExpect(jsonPath("$.listing.content.price.amount").value(200))
        .andExpect(jsonPath("$.listing.inReportingCurrency.amount.amount").value(220))
        .andExpect(jsonPath("$.listing.inReportingCurrency.amount.currency").value("CHF"));
    send(put("/api/currencies/reporting"), "{'currency':'GBP'}");
    detail(listing).andExpect(jsonPath("$.listing.inReportingCurrency").doesNotExist());
  }

  @Test
  void buyersAreToldUntilItHasArrivedEvenAfterPublishing() throws Exception {
    String purchase =
        id(send(post("/api/cymbals/" + cymbal + "/acquisitions"), "{'source':'EBAY'}"));
    String way = "/api/acquisitions/" + purchase + "/delivery";
    send(put(way), "{'shipped':false,'expectedFrom':'2099-01-03','expectedBy':'2099-01-07'}")
        .andExpect(status().isNoContent());
    String listing = id(start());
    detail(listing)
        .andExpect(jsonPath("$.listing.arrival.onItsWay").value(true))
        .andExpect(jsonPath("$.listing.arrival.expectedBy").value("2099-01-07"))
        .andExpect(jsonPath("$.listing.arrival.noteCurrent").value(true));
    assertThat(body(detail(listing)))
        .contains("Not here yet: I expect it between January 3, 2099 and January 7, 2099.");
    jdbc.update(
        "update sales.listing set status = 'PUBLISHED', price = 1, currency = 'MXN',"
            + " category = 'x', condition = 'GOOD'");

    send(put(way + "/arrival"), "{'arrivedOn':'2026-01-02'}").andExpect(status().isNoContent());
    detail(listing)
        .andExpect(jsonPath("$.listing.arrival.onItsWay").value(false))
        .andExpect(jsonPath("$.listing.arrival.noteCurrent").value(false));
    send(post("/api/listings/" + listing + "/delivery-note"), "{'version':0}")
        .andExpect(status().isNoContent());
    detail(listing)
        .andExpect(jsonPath("$.listing.status").value("PUBLISHED"))
        .andExpect(jsonPath("$.listing.arrival.noteCurrent").value(true));
    assertThat(body(detail(listing))).doesNotContain("Not here yet").contains("Meinl HCS Ride");
  }

  @Test
  void strangersSeeNoListings() throws Exception {
    mvc.perform(get("/api/listings").with(anonymous())).andExpect(status().isUnauthorized());
  }

  private ResultActions start() throws Exception {
    return send(post("/api/cymbals/" + cymbal + "/listings"), "{}");
  }

  private ResultActions detail(String listing) throws Exception {
    return mvc.perform(get("/api/listings/" + listing)).andExpect(status().isOk());
  }

  private ResultActions edit(String listing, long version, String photo) throws Exception {
    return send(
        put("/api/listings/" + listing),
        "{'version':%d,'title':'My ride','price':1500,'currency':'MXN','category':'Musical Instruments','condition':'GOOD','photos':['%s']}"
            .formatted(version, photo));
  }

  private ResultActions approve(String listing, long version) throws Exception {
    return send(
        post("/api/listings/" + listing + "/approval"), "{'version':%d}".formatted(version));
  }

  private ResultActions export(String listing) throws Exception {
    return send(post("/api/listings/export"), "{'listings':['%s']}".formatted(listing));
  }

  private ResultActions report(String listing, long version, String status, String url)
      throws Exception {
    return send(
        post("/api/listings/" + listing + "/status"),
        "{'version':%d,'status':'%s','url':%s}"
            .formatted(version, status, url == null ? "null" : "'" + url + "'"));
  }

  /** Uploads a real picture through the store and has it prepared. */
  private String photo() throws Exception {
    byte[] png = picture();
    String permission =
        body(
            send(
                    post("/api/cymbals/" + cymbal + "/media"),
                    "{'kind':'PHOTO','fileName':'front.png','contentType':'image/png','sizeBytes':%d}"
                        .formatted(png.length))
                .andExpect(status().isCreated()));
    var upload =
        HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
            .PUT(BodyPublishers.ofByteArray(png));
    JsonPath.<Map<String, String>>read(permission, "$.headers").forEach(upload::header);
    assertThat(browser.send(upload.build(), BodyHandlers.discarding()).statusCode()).isEqualTo(200);
    String id = JsonPath.read(permission, "$.id");
    send(post("/api/media/" + id + "/completion"), "").andExpect(status().is2xxSuccessful());
    worker.drain();
    return id;
  }

  private static byte[] picture() throws Exception {
    var image = new java.awt.image.BufferedImage(80, 60, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(image, "png", out);
    return out.toByteArray();
  }

  private static Map<String, byte[]> unzip(byte[] zip) throws Exception {
    Map<String, byte[]> files = new LinkedHashMap<>();
    try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
      for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
        files.put(entry.getName().replaceFirst("^[^/]+/", ""), in.readAllBytes());
      }
    }
    assertThat(List.copyOf(files.keySet())).contains("listings.csv", "manifest.json");
    return files;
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
