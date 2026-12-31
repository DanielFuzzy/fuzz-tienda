package com.cymbalvault.access;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.email.OutgoingStub;
import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Clients propose a price for a used cymbal, and the shop answers (ADR 0061). Here beside the
 * accounts, because whose offer it is matters as much as the price.
 */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class PriceOffersIT {

  private static final String PASSWORD = "a long enough secret";
  private static final String OWNER = "owner@vault.test";
  private static final String DRAWER = "d0000000-0000-4000-8000-000000000001";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutgoingStub emails;

  @LocalServerPort int port;

  private Browser shop;
  private String cymbal;

  @BeforeEach
  void setUp() throws Exception {
    jdbc.execute("truncate bargaining.offer, bargaining.fixed_price");
    jdbc.update("update bargaining.setting set enabled = false, minimum_percent = 70");
    jdbc.execute("truncate sales.listing cascade");
    jdbc.execute("truncate storage.placement, storage.movement");
    emails.switchOn(true);
    shop = new Browser(port);
    assertThat(shop.signIn("owner", "vault-dev").statusCode()).isEqualTo(204);
    cymbal = cymbalForSale();
  }

  @AfterEach
  void tearDown() {
    emails.switchOn(false);
    shop.close();
  }

  private static String email() {
    return "haggler-" + UUID.randomUUID() + "@example.com";
  }

  @Test
  void aClientOffersAndTheShopAccepts() throws Exception {
    String email = email();
    try (Browser client = new Browser(port);
        Browser visitor = new Browser(port)) {
      client.signUp(email, PASSWORD);
      assertThat(visitor.get(openness()).body()).isEqualTo("{\"open\":false}");
      assertThat(offer(client, 2800).body()).as("off at first").contains("offers_off");

      switchOn(70);
      assertThat(visitor.get(openness()).body()).isEqualTo("{\"open\":true}");
      assertThat(visitor.json("POST", "/api/me/offers", body(2800)).statusCode()).isEqualTo(401);
      assertThat(offer(client, 2000).body()).contains("offer_too_low", "2100 MXN");
      assertThat(offer(client, 3000).body()).contains("offer_not_below_price");

      HttpResponse<String> made = offer(client, 2800);
      assertThat(made.statusCode()).isEqualTo(201);
      assertThat(made.body()).contains("\"state\":\"PENDING\"", "\"asked\":3000.00");
      assertThat(offer(client, 2900).body()).as("one open at a time").contains("offer_open");

      OutgoingStub.Sent toShop = emails.awaitEmail(OWNER, "Nueva oferta de $2,800.00 MXN");
      assertThat(toShop.email().html()).contains(email, "Ride", "/offers");

      String open = shop.get("/api/offers").body();
      assertThat(JsonPath.<String>read(open, "$[0].clientEmail")).isEqualTo(email);
      String id = JsonPath.read(open, "$[0].id");
      int version = JsonPath.read(open, "$[0].version");
      assertThat(answer(id, "accept", version + 1, null).statusCode())
          .as("somebody else answered in the meantime")
          .isEqualTo(409);
      assertThat(answer(id, "accept", version, null).statusCode()).isEqualTo(204);
      assertThat(answer(id, "decline", version + 1, null).body()).contains("offer_not_waiting");

      OutgoingStub.Sent toClient = emails.awaitEmail(email, "Aceptamos tu oferta");
      assertThat(toClient.email().text()).contains("$2,800.00 MXN", "/catalogo/ofertas");
      String mine = client.get("/api/me/offers").body();
      assertThat(JsonPath.<String>read(mine, "$[0].state")).isEqualTo("ACCEPTED");
      assertThat(mine).doesNotContain("answeredBy", "owner");
    }
  }

  @Test
  void theShopCountersAndTheClientTakesIt() throws Exception {
    String email = email();
    switchOn(80);
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      String id = JsonPath.read(offer(client, 2500).body(), "$.id");
      assertThat(answer(id, "counter", 0, 2400).body()).contains("counter_out_of_range");
      assertThat(answer(id, "counter", 0, 2850).statusCode()).isEqualTo(204);
      assertThat(emails.awaitEmail(email, "Te proponemos $2,850.00 MXN").email().text())
          .contains("Lo dejo en 2850");

      HttpResponse<String> taken = client.json("POST", "/api/me/offers/" + id + "/accept", "");
      assertThat(taken.statusCode()).isEqualTo(200);
      assertThat(taken.body()).contains("\"state\":\"ACCEPTED\"", "\"agreed\":2850.00");
      emails.awaitEmail(OWNER, "Precio acordado: $2,850.00 MXN");

      try (Browser other = new Browser(port)) {
        other.signUp(email(), PASSWORD);
        String second = JsonPath.read(offer(other, 2900).body(), "$.id");
        assertThat(answer(second, "accept", 0, null).body())
            .as("one agreed price per cymbal")
            .contains("cymbal_agreed");
      }
    }
  }

  @Test
  void eachClientSeesOnlyTheirOwnAndCanTakeItBack() throws Exception {
    switchOn(70);
    try (Browser ana = new Browser(port);
        Browser beto = new Browser(port)) {
      ana.signUp(email(), PASSWORD);
      beto.signUp(email(), PASSWORD);
      String id = JsonPath.read(offer(ana, 2600).body(), "$.id");
      assertThat(beto.get("/api/me/offers").body()).isEqualTo("[]");
      assertThat(beto.json("POST", "/api/me/offers/" + id + "/withdraw", "").statusCode())
          .isEqualTo(404);
      assertThat(ana.json("POST", "/api/me/offers/" + id + "/withdraw", "").body())
          .contains("\"state\":\"WITHDRAWN\"");
      assertThat(offer(ana, 2700).statusCode()).as("a second try").isEqualTo(201);
      assertThat(beto.status("/api/offers")).isEqualTo(403);
    }
  }

  @Test
  void aFixedPriceTakesNoOffersAndOldOnesExpire() throws Exception {
    switchOn(70);
    try (Browser client = new Browser(port)) {
      client.signUp(email(), PASSWORD);
      String id = JsonPath.read(offer(client, 2600).body(), "$.id");
      jdbc.update(
          "update bargaining.offer set expires_at = ? where id = ?::uuid",
          Timestamp.from(Instant.now().minusSeconds(60)),
          id);
      assertThat(JsonPath.<String>read(client.get("/api/me/offers").body(), "$[0].state"))
          .isEqualTo("EXPIRED");

      HttpResponse<String> fixed =
          shop.json("PUT", "/api/offers/cymbals/" + cymbal, "{\"fixedPrice\":true}");
      assertThat(fixed.statusCode()).isEqualTo(200);
      try (Browser visitor = new Browser(port)) {
        assertThat(visitor.get(openness()).body()).isEqualTo("{\"open\":false}");
      }
      assertThat(offer(client, 2600).body()).contains("offers_fixed");
    }
  }

  @Test
  void aDeletedAccountLeavesNoOffers() throws Exception {
    switchOn(70);
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      offer(client, 2600);
      UUID account =
          jdbc.queryForObject("select id from access.account where email = ?", UUID.class, email);
      assertThat(client.delete("/api/me").statusCode()).isEqualTo(204);
      Integer left =
          jdbc.queryForObject(
              "select count(*) from bargaining.offer where account_id = ?", Integer.class, account);
      assertThat(left).isZero();
    }
  }

  private String openness() {
    return "/api/showroom/cymbals/" + cymbal + "/offers";
  }

  private void switchOn(int percent) throws Exception {
    HttpResponse<String> changed =
        shop.json(
            "PUT", "/api/offers/rules", "{\"enabled\":true,\"minimumPercent\":" + percent + "}");
    assertThat(changed.statusCode()).isEqualTo(200);
  }

  private String body(int amount) {
    return "{\"cymbalId\":\"%s\",\"amount\":%d,\"message\":\"¿Lo dejas en menos?\"}"
        .formatted(cymbal, amount);
  }

  private HttpResponse<String> offer(Browser client, int amount) throws Exception {
    return client.json("POST", "/api/me/offers", body(amount));
  }

  private HttpResponse<String> answer(String id, String how, int version, Integer price)
      throws Exception {
    String json =
        "{\"version\":%d,\"note\":\"Lo dejo en 2850\",\"price\":%s}".formatted(version, price);
    return shop.json("POST", "/api/offers/" + id + "/" + how, json);
  }

  /** Stands in the first case with a listing for 3,000 pesos, so that it can be bought. */
  private String cymbalForSale() throws Exception {
    String brand =
        id(send(post("/api/manufacturers"), "{'name':'Brand %s'}".formatted(UUID.randomUUID())));
    String model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'HHX','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)));
    String id =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s','weightGrams':2100,'weightSource':'ESTIMATED'},'sellingPrice':2000}"
                    .formatted(model)));
    Long version =
        jdbc.queryForObject("select version from storage.drawer where number = 1", Long.class);
    send(
            post("/api/cymbals/" + id + "/drawer/placement"),
            "{'drawerId':'%s','drawerVersion':%d,'compartment':3,'frontToBack':0}"
                .formatted(DRAWER, version))
        .andExpect(status().is2xxSuccessful());
    jdbc.update(
        """
        insert into sales.listing (id, cymbal_id, marketplace, provider, status, title, description,
            price, currency, category, condition, url, created_at, updated_at, version)
        values (gen_random_uuid(), ?::uuid, 'FACEBOOK', 'ZAPLISTER', 'PUBLISHED', 'Ride', 'Used',
            3000, 'MXN', 'Music', 'GOOD', 'https://facebook.com/item/1', now(), now(), 0)
        """,
        id);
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
    String body =
        result
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
    return JsonPath.read(body, "$.id");
  }
}
