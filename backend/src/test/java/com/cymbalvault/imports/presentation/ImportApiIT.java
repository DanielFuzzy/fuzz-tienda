package com.cymbalvault.imports.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static com.cymbalvault.ScoutProviderStub.listing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.ScoutProviderStub;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** A purchase on eBay, followed from the find in Gear Scout to the cymbal in the vault. */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class ImportApiIT {

  private static final String EBAY = "'price':49.95,'shipping':14.95,'salesTax':5.35";
  private static final String CHARGES = "'fee':13,'importTax':0,'iva':2.08";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ScoutProviderStub market;
  @Autowired OutboxWorker worker;

  private int version;

  @BeforeEach
  void empty() {
    jdbc.execute("truncate imports.journey cascade");
    jdbc.execute("truncate acquisition.record cascade");
    jdbc.execute("truncate collection.manufacturer cascade");
    jdbc.execute(
        "truncate marketwatch.search_definition, marketwatch.offer, marketwatch.usage cascade");
    jdbc.update("delete from messaging.outbox");
    market.reset();
    version = 0;
  }

  @Test
  void followsAPurchaseToTheVaultAndRecordsWhatItReallyCost() throws Exception {
    String id = start("");
    one(id)
        .andExpect(jsonPath("$.step").value("BOUGHT"))
        .andExpect(jsonPath("$.next").value("SHIPPED"))
        .andExpect(jsonPath("$.waitingFor").value("SELLER"))
        .andExpect(jsonPath("$.expected.total").value(85.33))
        .andExpect(jsonPath("$.paid.total").value(70.25))
        .andExpect(jsonPath("$.paid.complete").value(false));

    step(id, "SHIPPED", "2026-01-03", ",'numbers':{'carrier':'USPS','tracking':'9400'}");
    step(id, "IN_LAREDO", "2026-01-07", ",'numbers':{'operation':'OP-1'}");
    one(id)
        .andExpect(jsonPath("$.numbers.tracking").value("9400"))
        .andExpect(jsonPath("$.numbers.operation").value("OP-1"))
        .andExpect(jsonPath("$.freeUntil").value("2026-01-21"))
        .andExpect(jsonPath("$.answerBy").value("2026-02-05"));

    change(put(at(id) + "/receipt/request"), "'on':'2026-01-08'");
    one(id).andExpect(jsonPath("$.waitingFor").value("OWNER"));
    change(put(at(id) + "/receipt/sent"), "'on':'2026-01-08'");

    step(id, "CHARGED", "2026-01-09", ",'charges':{" + CHARGES + "}");
    one(id).andExpect(jsonPath("$.paid.toEstafeta").value(15.08));
    mvc.perform(delete(at(id) + "/steps/last?version=" + version++).with(csrfCookie()))
        .andExpect(status().isNoContent());
    one(id)
        .andExpect(jsonPath("$.step").value("IN_LAREDO"))
        .andExpect(jsonPath("$.paid.fee").isEmpty());
    step(id, "CHARGED", "2026-01-09", ",'charges':{" + CHARGES + "}");
    step(id, "PAID", "2026-01-09", "");
    step(id, "IN_MEXICO", "2026-01-12", ",'numbers':{'estafeta':'GUIA'}");
    step(id, "DELIVERED", "2026-01-15", "");

    String cymbal = cymbal();
    change(
        put(at(id) + "/cymbal"), "'on':'2026-01-15','cymbalId':'" + cymbal + "','onlyLink':false");
    one(id)
        .andExpect(jsonPath("$.open").value(false))
        .andExpect(jsonPath("$.cymbal.id").value(cymbal))
        .andExpect(jsonPath("$.steps.length()").value(8));
    mvc.perform(get("/api/cymbals/" + cymbal + "/acquisitions"))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].total.amount").value(85.33))
        .andExpect(jsonPath("$[0].total.currency").value("USD"));
    mvc.perform(get("/api/imports?open=true")).andExpect(jsonPath("$.length()").value(0));
    mvc.perform(get("/api/imports")).andExpect(jsonPath("$.length()").value(1));
  }

  @Test
  void neverCountsThePurchaseOfACymbalTwice() throws Exception {
    String cymbal = cymbal();
    send(
            post("/api/cymbals/" + cymbal + "/acquisitions"),
            "{'source':'EBAY','currency':'USD','price':50}")
        .andExpect(status().isCreated());
    String id = delivered();
    String request = "'on':'2026-01-15','cymbalId':'" + cymbal + "'";

    send(put(at(id) + "/cymbal"), "{'version':" + version + "," + request + ",'onlyLink':false}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("import_purchase_exists"));
    one(id).andExpect(jsonPath("$.step").value("DELIVERED"));

    change(put(at(id) + "/cymbal"), request + ",'onlyLink':true");
    mvc.perform(get("/api/cymbals/" + cymbal + "/acquisitions"))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].total.amount").value(50.0));
  }

  @Test
  void marksTheFindAsPurchasedAndFollowsItOnce() throws Exception {
    market.pages.add(List.of(listing("i1", "49.95")));
    String search =
        created(
            send(
                post("/api/marketwatch/search-definitions"),
                "{'search':{'name':'Crash','priority':'HIGH','criteria':{'category':'CYMBALS','brand':'Zildjian',"
                    + "'currency':'USD','shipsToCountry':'MX'}},'subscriptions':[{'provider':'stub',"
                    + "'schedule':{'kind':'EVERY_HOURS','hours':1,'zone':'UTC'}}]}"));
    String subscription =
        jdbc.queryForObject("select id::text from marketwatch.subscription", String.class);
    assertThat(search).isNotBlank();
    send(post("/api/marketwatch/subscriptions/" + subscription + "/run"), "{}");
    worker.drain();
    String find = jdbc.queryForObject("select id::text from marketwatch.offer", String.class);

    String id = start("'offerId':'" + find + "',");
    one(id).andExpect(jsonPath("$.offerId").value(find));
    mvc.perform(get("/api/marketwatch/opportunities/" + find))
        .andExpect(jsonPath("$.offer.state").value("PURCHASED"));
    send(post("/api/imports"), purchase("'offerId':'" + find + "',"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("import_followed_already"));
  }

  @Test
  void refusesWhatWasChangedElsewhereAndKeepsACancelledOne() throws Exception {
    String id = start("");
    send(post(at(id) + "/steps"), "{'version':7,'step':'SHIPPED','on':'2026-01-03'}")
        .andExpect(status().isConflict());
    change(put(at(id) + "/cancellation"), "'on':'2026-01-04','reason':'Refunded'");
    one(id)
        .andExpect(jsonPath("$.open").value(false))
        .andExpect(jsonPath("$.cancellation.reason").value("Refunded"));
    mvc.perform(delete(at(id) + "/cancellation?version=" + version).with(csrfCookie()))
        .andExpect(status().isNoContent());
    one(id).andExpect(jsonPath("$.open").value(true));
    mvc.perform(get("/api/imports/" + cymbal())).andExpect(status().isNotFound());
  }

  private String delivered() throws Exception {
    String id = start("");
    step(id, "SHIPPED", "2026-01-03", "");
    step(id, "IN_LAREDO", "2026-01-07", "");
    step(id, "CHARGED", "2026-01-09", ",'charges':{" + CHARGES + "}");
    step(id, "PAID", "2026-01-09", "");
    step(id, "IN_MEXICO", "2026-01-12", "");
    step(id, "DELIVERED", "2026-01-15", "");
    return id;
  }

  private String start(String more) throws Exception {
    return created(send(post("/api/imports"), purchase(more)));
  }

  private static String purchase(String more) {
    return "{"
        + more
        + "'name':'Planet Z','orderNumber':'12-3','boughtOn':'2026-01-02','expected':{"
        + EBAY
        + ","
        + CHARGES
        + "},'paid':{"
        + EBAY
        + "}}";
  }

  private void step(String id, String step, String day, String more) throws Exception {
    change(post(at(id) + "/steps"), "'step':'" + step + "','on':'" + day + "'" + more);
  }

  private void change(MockHttpServletRequestBuilder request, String fields) throws Exception {
    send(request, "{'version':" + version + "," + fields + "}").andExpect(status().isNoContent());
    version++;
  }

  private ResultActions one(String id) throws Exception {
    return mvc.perform(get(at(id))).andExpect(status().isOk());
  }

  private static String at(String id) {
    return "/api/imports/" + id;
  }

  private String cymbal() throws Exception {
    String brand = created(send(post("/api/manufacturers"), "{'name':'Zildjian'}"));
    String model =
        created(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'Planet Z','name':'Crash Ride','type':'CRASH_RIDE','diameterInches':18}"
                    .formatted(brand)));
    return created(
        send(
            post("/api/cymbals"),
            "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String created(ResultActions result) throws Exception {
    return JsonPath.read(
        result
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8),
        "$.id");
  }
}
