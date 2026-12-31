package com.cymbalvault.gifts.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/** The owner prepares gifts, and visitors without a session find them. */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class GiftApiIT {

  private static final String ANA = "a".repeat(32);
  private static final String BEN = "b".repeat(32);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void empty() {
    jdbc.execute("truncate gifts.campaign cascade");
  }

  @Test
  void appearsOnlyWhileItIsActive() throws Exception {
    String gift = create("PICK", 2);
    assertHidden(gift);
    resume(gift);
    visit(null)
        .andExpect(jsonPath("$[0].id").value(gift))
        .andExpect(jsonPath("$[0].placement.displayCase").value(2))
        .andExpect(jsonPath("$[0].placement.column").value(4))
        .andExpect(jsonPath("$[0].claim").doesNotExist());

    period(gift, "1 hour", "2 days");
    assertStage(gift, "SCHEDULED");
    assertHidden(gift);
    period(gift, "-2 days", "-1 second");
    assertStage(gift, "EXPIRED");
    assertHidden(gift);
    period(gift, "-1 day", "1 day");
    step(gift, "pause").andExpect(status().isNoContent());
    assertStage(gift, "PAUSED");
    assertHidden(gift);
    resume(gift);
    assertStage(gift, "ACTIVE");
    visit(null).andExpect(jsonPath("$.length()").value(1));
  }

  @Test
  void findingItAgainTakesNothingMore() throws Exception {
    String gift = active(2);
    ResultActions first = discover(gift, null).andExpect(status().isOk());
    String code = JsonPath.read(body(first), "$.code");
    assertThat(code).matches("FUZZ-[A-Z2-9]{5}");
    assertThat(JsonPath.<String>read(body(first), "$.heldUntil")).isNotBlank();
    String header = first.andReturn().getResponse().getHeader("Set-Cookie");
    assertThat(header).contains("HttpOnly", "SameSite=Lax", "Path=/");
    String visitor = header.replaceAll("^visitor=([0-9a-f]{32});.*", "$1");
    assertThat(visitor).hasSize(32);

    for (int i = 0; i < 3; i++) {
      discover(gift, visitor).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(code));
    }
    assertStock(gift, 1, 1, 0);
    visit(visitor).andExpect(jsonPath("$[0].claim.code").value(code));
    visit(null).andExpect(jsonPath("$[0].claim").doesNotExist());
    // The cookie itself is nowhere in the database.
    assertThat(jdbc.queryForObject("select visitor from gifts.claim", String.class))
        .hasSize(64)
        .doesNotContain(visitor);
  }

  @Test
  void theLastOneIsGivenOnlyOnce() throws Exception {
    String gift = active(1);
    discover(gift, ANA).andExpect(status().isOk());
    assertStage(gift, "EXHAUSTED");
    assertUnavailable(gift, BEN);
    visit(BEN).andExpect(jsonPath("$").isEmpty());
    // Whoever has it still sees it, also while it is paused.
    step(gift, "pause").andExpect(status().isNoContent());
    visit(ANA).andExpect(jsonPath("$[0].claim.code").isNotEmpty());
    discover(gift, ANA).andExpect(status().isOk());
  }

  @Test
  void manyAtOnceNeverGetMoreThanThereIs() throws Exception {
    String gift = active(3);
    List<Callable<Integer>> visitors = new ArrayList<>();
    for (int i = 0; i < 24; i++) {
      // Every visitor clicks twice.
      String visitor = "%032x".formatted(i / 2);
      visitors.add(() -> discover(gift, visitor).andReturn().getResponse().getStatus());
    }
    try (var pool = Executors.newFixedThreadPool(8)) {
      for (Future<Integer> answer : pool.invokeAll(visitors)) {
        assertThat(answer.get()).isIn(200, 409);
      }
    }
    assertThat(jdbc.queryForObject("select count(*) from gifts.claim", Integer.class)).isEqualTo(3);
    assertStock(gift, 0, 3, 0);
  }

  @Test
  void whatIsNotBoughtInTimeGoesBack() throws Exception {
    String gift = active(1);
    String code = JsonPath.read(body(discover(gift, ANA)), "$.code");
    letTimePass();
    assertStock(gift, 1, 0, 0);
    owner(get("/api/gifts/claims")).andExpect(jsonPath("$[0].stage").value("EXPIRED"));
    visit(ANA).andExpect(jsonPath("$[0].claim").doesNotExist());

    // Found again, it is the same claim with a new time.
    discover(gift, ANA).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(code));
    assertStock(gift, 0, 1, 0);
    letTimePass();
    discover(gift, BEN).andExpect(status().isOk());
    assertUnavailable(gift, ANA);
    claimStep(claim(code), "confirmation").andExpect(status().isConflict());
  }

  @Test
  void theOwnerConfirmsAndDelivers() throws Exception {
    String gift = active(2);
    String code = JsonPath.read(body(discover(gift, ANA)), "$.code");
    // Visitors may leave out the beginning, and write as they like.
    String claim = claim(code.substring(5).toLowerCase());
    claimStep(claim, "delivery").andExpect(status().isConflict());
    claimStep(claim, "confirmation").andExpect(status().isNoContent());
    letTimePass();
    visit(ANA)
        .andExpect(jsonPath("$[0].claim.code").value(code))
        .andExpect(jsonPath("$[0].claim.heldUntil").doesNotExist());
    claimStep(claim, "delivery").andExpect(status().isNoContent());
    assertStock(gift, 1, 0, 1);
    claimStep(claim, "release").andExpect(status().isConflict());
    // One per visitor, although one is left.
    assertUnavailable(gift, ANA);
    visit(ANA).andExpect(jsonPath("$").isEmpty());

    discover(gift, BEN).andExpect(status().isOk());
    String other = JsonPath.read(body(owner(get("/api/gifts/claims"))), "$[0].id");
    claimStep(other, "release").andExpect(status().isNoContent());
    assertStock(gift, 1, 0, 1);
  }

  @Test
  void editingRespectsWhatIsTaken() throws Exception {
    String gift = active(3);
    discover(gift, ANA);
    discover(gift, BEN);
    String edit = "{'version':1,'details':%s}";
    send(put("/api/gifts/" + gift), edit.formatted(details("PICK", 1)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("gift_quantity_taken"));
    send(put("/api/gifts/" + gift), edit.formatted(details("STICKS", 2)))
        .andExpect(status().isNoContent());
    assertStage(gift, "EXHAUSTED");
    send(put("/api/gifts/" + gift), edit.formatted(details("PICK", 9)))
        .andExpect(jsonPath("$.code").value("stale_version"));
    send(post("/api/gifts"), details("PICK", 0)).andExpect(status().isUnprocessableContent());
  }

  @Test
  void showsTheOwnPictureOnlyWithTheGift() throws Exception {
    String gift = create("OWN", 1);
    step(gift, "resume").andExpect(jsonPath("$.code").value("gift_picture_missing"));
    mvc.perform(
            put("/api/gifts/" + gift + "/picture")
                .with(csrfCookie())
                .content(new ClassPathResource("media/plain.png").getContentAsByteArray()))
        .andExpect(status().isNoContent());
    String picture = "/api/showroom/gifts/" + gift + "/picture";
    mvc.perform(get(picture).with(anonymous())).andExpect(status().isNotFound());
    resume(gift);
    byte[] shown =
        mvc.perform(get(picture).with(anonymous()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(new String(shown, 1, 3, StandardCharsets.US_ASCII)).isEqualTo("PNG");
  }

  @Test
  void aFloodIsSlowedDown() throws Exception {
    String gift = active(100);
    for (int i = 0; i < 10; i++) {
      discover(gift, "%032x".formatted(i)).andExpect(status().isOk());
    }
    discover(gift, ANA).andExpect(jsonPath("$.code").value("gift_busy"));
    assertStock(gift, 90, 10, 0);
  }

  @Test
  void visitorsOnlyLearnWhatIsPublicAndOnlyTake() throws Exception {
    String gift = active(77);
    discover(gift, ANA);
    String shown = body(visit(ANA));
    assertThat(shown).doesNotContain("secret", "uantity", "version");
    // A new field has to be added here, and so be looked at.
    assertThat(JsonPath.<Map<String, Object>>read(shown, "$[0]"))
        .containsOnlyKeys("id", "name", "description", "figure", "placement", "claim");
    assertThat(JsonPath.<Map<String, Object>>read(shown, "$[0].placement"))
        .containsOnlyKeys("displayCase", "column", "x", "size", "angle");
    assertThat(JsonPath.<Map<String, Object>>read(shown, "$[0].claim"))
        .containsOnlyKeys("code", "heldUntil");

    String claim = JsonPath.read(body(owner(get("/api/gifts/claims"))), "$[0].id");
    for (var request :
        List.of(
            get("/api/gifts"),
            get("/api/gifts/" + gift),
            get("/api/gifts/claims"),
            post("/api/gifts"),
            put("/api/gifts/" + gift),
            put("/api/gifts/" + gift + "/picture"),
            post("/api/gifts/" + gift + "/pause"),
            post("/api/gifts/" + gift + "/resume"),
            post("/api/gifts/claims/" + claim + "/confirmation"),
            post("/api/gifts/claims/" + claim + "/delivery"),
            post("/api/gifts/claims/" + claim + "/release"),
            post("/api/showroom/gifts"),
            put("/api/showroom/gifts/" + gift + "/discover"),
            post("/api/showroom/gifts/" + gift + "/picture"))) {
      mvc.perform(request.with(anonymous()).with(csrfCookie()))
          .andExpect(status().isUnauthorized());
    }
    // Another website can't take gifts in the name of a visitor.
    mvc.perform(post("/api/showroom/gifts/" + gift + "/discover").with(anonymous()))
        .andExpect(status().is4xxClientError());
    assertUnavailable(UUID.randomUUID().toString(), ANA);
  }

  private String active(int quantity) throws Exception {
    String gift = create("PICK", quantity);
    resume(gift);
    return gift;
  }

  private String create(String figure, int quantity) throws Exception {
    return JsonPath.read(
        body(send(post("/api/gifts"), details(figure, quantity)).andExpect(status().isCreated())),
        "$.id");
  }

  private static String details(String figure, int quantity) {
    return "{'name':'Plumilla','description':'Para guitarra','note':'secret-note','figure':'%s','totalQuantity':%d,'startsAt':'2020-01-01T00:00:00Z','endsAt':'2099-01-01T00:00:00Z','holdHours':48,'placement':{'displayCase':2,'column':4,'x':0.5,'size':1,'angle':15}}"
        .formatted(figure, quantity);
  }

  private void resume(String gift) throws Exception {
    step(gift, "resume").andExpect(status().isNoContent());
  }

  private ResultActions step(String gift, String step) throws Exception {
    Long version =
        jdbc.queryForObject(
            "select version from gifts.campaign where id = ?::uuid", Long.class, gift);
    return send(post("/api/gifts/" + gift + "/" + step), "{'version':%d}".formatted(version));
  }

  private ResultActions claimStep(String claim, String step) throws Exception {
    return send(post("/api/gifts/claims/" + claim + "/" + step), "");
  }

  private String claim(String code) throws Exception {
    return JsonPath.read(
        body(
            owner(get("/api/gifts/claims").param("code", code))
                .andExpect(jsonPath("$.length()").value(1))),
        "$[0].id");
  }

  private void period(String gift, String from, String to) {
    jdbc.update(
        "update gifts.campaign set starts_at = now() + ?::interval, ends_at = now() + ?::interval"
            + " where id = ?::uuid",
        from,
        to,
        gift);
  }

  private void letTimePass() {
    jdbc.update("update gifts.claim set held_until = now() - interval '1 second'");
  }

  private void assertStage(String gift, String stage) throws Exception {
    owner(get("/api/gifts/" + gift)).andExpect(jsonPath("$.stage").value(stage));
  }

  private void assertStock(String gift, int available, int reserved, int delivered)
      throws Exception {
    owner(get("/api/gifts/" + gift))
        .andExpect(jsonPath("$.available").value(available))
        .andExpect(jsonPath("$.reserved").value(reserved))
        .andExpect(jsonPath("$.delivered").value(delivered));
  }

  private void assertHidden(String gift) throws Exception {
    visit(ANA).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    assertUnavailable(gift, ANA);
  }

  private void assertUnavailable(String gift, String visitor) throws Exception {
    discover(gift, visitor)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("gift_unavailable"));
  }

  private ResultActions visit(String visitor) throws Exception {
    return mvc.perform(as(visitor, get("/api/showroom/gifts")));
  }

  private ResultActions discover(String gift, String visitor) throws Exception {
    return mvc.perform(as(visitor, post("/api/showroom/gifts/" + gift + "/discover")));
  }

  private static MockHttpServletRequestBuilder as(
      String visitor, MockHttpServletRequestBuilder request) {
    return request
        .with(anonymous())
        .with(csrfCookie())
        .with(sent -> {
          if (visitor != null) {
            sent.setCookies(sent.getCookies()[0], new Cookie("visitor", visitor));
          }
          return sent;
        });
  }

  private ResultActions owner(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request).andExpect(status().isOk());
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
