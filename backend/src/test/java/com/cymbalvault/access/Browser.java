package com.cymbalvault.access;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/** One person's browser over real HTTP, so that cookies and sessions behave as they do there. */
public final class Browser implements AutoCloseable {

  private final int port;
  private final CookieManager cookies = new CookieManager();
  private final HttpClient client;

  public Browser(int port) throws Exception {
    this.port = port;
    this.client = HttpClient.newBuilder().cookieHandler(cookies).build();
    get("/api/auth/session");
  }

  public HttpResponse<String> get(String path) throws Exception {
    return send("GET", path, null, null);
  }

  public HttpResponse<String> delete(String path) throws Exception {
    return send("DELETE", path, null, null);
  }

  public HttpResponse<String> json(String method, String path, String body) throws Exception {
    return send(method, path, "application/json", body);
  }

  public HttpResponse<String> signIn(String login, String password) throws Exception {
    return send(
        "POST",
        "/api/auth/login",
        "application/x-www-form-urlencoded",
        "username="
            + URLEncoder.encode(login, StandardCharsets.UTF_8)
            + "&password="
            + URLEncoder.encode(password, StandardCharsets.UTF_8));
  }

  public HttpResponse<String> signUp(String email, String password) throws Exception {
    return json(
        "POST",
        "/api/auth/signup",
        """
        {"email":"%s","password":"%s","name":"Test Client","language":"es"}\
        """
            .formatted(email, password));
  }

  public HttpResponse<String> google(String token) throws Exception {
    return json("POST", "/api/auth/google", "{\"credential\":\"" + token + "\"}");
  }

  /** Signing out also drops the CSRF cookie, so the page asks for a new one, as the app does. */
  public HttpResponse<String> signOut() throws Exception {
    HttpResponse<String> response = send("POST", "/api/auth/logout", null, "");
    get("/api/auth/session");
    return response;
  }

  public int status(String path) throws Exception {
    return get(path).statusCode();
  }

  private HttpResponse<String> send(String method, String path, String type, String body)
      throws Exception {
    String token =
        cookies.getCookieStore().getCookies().stream()
            .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
            .map(HttpCookie::getValue)
            .findFirst()
            .orElse("none");
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("X-XSRF-TOKEN", token)
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (type != null) {
      request.header("Content-Type", type);
    }
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  @Override
  public void close() {
    client.close();
  }
}
