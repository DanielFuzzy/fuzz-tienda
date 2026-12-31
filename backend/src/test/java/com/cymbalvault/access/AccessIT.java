package com.cymbalvault.access;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@IntegrationTest
class AccessIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

  @LocalServerPort int port;

  @Value("${cymbal-vault.media.endpoint}")
  String bucketEndpoint;

  @Test
  void healthIsPublicAndRevealsNoDetails() throws Exception {
    for (String path : new String[] {"", "/liveness", "/readiness"}) {
      mvc.perform(get("/actuator/health" + path))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.status").value("UP"))
          .andExpect(jsonPath("$.components").doesNotExist());
    }
  }

  @Test
  void everythingElseNeedsALogin() throws Exception {
    mvc.perform(get("/api/cymbals")).andExpect(status().isUnauthorized());
    mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
  }

  /** Real HTTP, so that the cookies and the session behave as they do for the browser. */
  @Test
  void ownerSignsInWithTheCookieTokenUsesTheApiAndSignsOut() throws Exception {
    CookieManager cookies = new CookieManager();
    try (HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build()) {
      assertThat(call(client, cookies, "GET", "/api/auth/session", "").body())
          .contains("\"authenticated\":false");

      assertThat(
              call(client, cookies, "POST", "/api/auth/login", "username=owner&password=vault-dev")
                  .statusCode())
          .isEqualTo(204);
      assertThat(call(client, cookies, "GET", "/api/auth/session", "").body()).contains("owner");
      assertThat(call(client, cookies, "GET", "/api/cymbals", "").statusCode()).isEqualTo(200);

      assertThat(call(client, cookies, "POST", "/api/auth/logout", "").statusCode()).isEqualTo(204);
      assertThat(call(client, cookies, "GET", "/api/cymbals", "").statusCode()).isEqualTo(401);
    }
  }

  @Test
  void sessionIsStoredWithoutTheCredentials() throws Exception {
    CookieManager cookies = new CookieManager();
    try (HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build()) {
      call(client, cookies, "GET", "/api/auth/session", "");
      call(client, cookies, "POST", "/api/auth/login", "username=owner&password=vault-dev");
      assertThat(call(client, cookies, "GET", "/api/cymbals", "").statusCode()).isEqualTo(200);

      // As if it had been made with an earlier password.
      jdbc.update(
          "update access.session_attributes set attribute_bytes = decode(?, 'hex')", text("old"));
      assertThat(call(client, cookies, "GET", "/api/cymbals", "").statusCode()).isEqualTo(401);
    }
  }

  private static String text(String value) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    new ObjectOutputStream(bytes).writeObject(value);
    return HexFormat.of().formatHex(bytes.toByteArray());
  }

  @Test
  void browserIsToldWhatThePageMayDo() throws Exception {
    mvc.perform(get("/api/auth/session"))
        .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
        .andExpect(
            header()
                .string(
                    "Content-Security-Policy",
                    containsString("connect-src 'self' " + bucketEndpoint)))
        .andExpect(
            header()
                .string(
                    "Content-Security-Policy",
                    matchesPattern(
                        ".*; img-src 'self' [^;]*"
                            + bucketEndpoint
                            + " https://i\\.ebayimg\\.com;.*")))
        // Only pictures, and nothing else, may come from eBay.
        .andExpect(
            header().string("Content-Security-Policy", not(matchesPattern(".*ebayimg.*ebayimg.*"))))
        .andExpect(header().string("Permissions-Policy", containsString("microphone=(self)")))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("X-Frame-Options", "DENY"));
  }

  /** Everything outside these paths counts as a public file of the web application. */
  @Test
  void noDataIsServedOutsideTheProtectedPaths() {
    assertThat(mappings.getHandlerMethods().keySet())
        .flatExtracting(RequestMappingInfo::getPatternValues)
        .isNotEmpty()
        .allMatch(path ->
            path.matches(
                "/(api|actuator|v3|swagger-ui)/.*|/error|/swagger-ui.html|/v3/api-docs.*"));
  }

  private HttpResponse<String> call(
      HttpClient client, CookieManager cookies, String method, String path, String form)
      throws Exception {
    String token =
        cookies.getCookieStore().getCookies().stream()
            .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
            .map(HttpCookie::getValue)
            .findFirst()
            .orElse("none");
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("X-XSRF-TOKEN", token)
            .method(method, HttpRequest.BodyPublishers.ofString(form))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void wrongPasswordAndMissingTokenAreRejected() throws Exception {
    mvc.perform(
            post("/api/auth/login")
                .param("username", "owner")
                .param("password", "nope")
                .with(csrfCookie()))
        .andExpect(status().isUnauthorized());
    mvc.perform(post("/api/auth/login").param("username", "owner").param("password", "vault-dev"))
        .andExpect(status().isForbidden());
  }
}
