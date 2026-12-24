package com.cymbalvault.access;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class AccessIT {

  @Autowired MockMvc mvc;
  @LocalServerPort int port;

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
