package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Favorites and the cart of the shop, seen from the browsers of two clients. Here beside the
 * accounts, because whose list it is and what happens when an account goes is what matters.
 */
@IntegrationTest
class ShopListsIT {

  private static final String PASSWORD = "a long enough secret";

  @Autowired JdbcTemplate jdbc;

  @LocalServerPort int port;

  private static String email() {
    return "shopper-" + UUID.randomUUID() + "@example.com";
  }

  @Test
  void eachClientKeepsTheirOwnFavoritesAndCart() throws Exception {
    String crash = UUID.randomUUID().toString();
    String ride = UUID.randomUUID().toString();
    try (Browser ana = new Browser(port);
        Browser beto = new Browser(port)) {
      ana.signUp(email(), PASSWORD);
      beto.signUp(email(), PASSWORD);

      assertThat(ana.json("PUT", "/api/me/favorites/" + crash, null).statusCode()).isEqualTo(204);
      assertThat(ana.json("PUT", "/api/me/favorites/" + ride, null).statusCode()).isEqualTo(204);
      assertThat(ana.json("PUT", "/api/me/favorites/" + crash, null).statusCode())
          .as("a second tap")
          .isEqualTo(204);
      assertThat(ana.json("PUT", "/api/me/cart/" + ride, null).statusCode()).isEqualTo(204);

      String favorites = ana.get("/api/me/favorites").body();
      assertThat(favorites).contains(crash, ride);
      assertThat(favorites.indexOf(ride)).as("newest first").isLessThan(favorites.indexOf(crash));
      assertThat(ana.get("/api/me/cart").body()).contains(ride).doesNotContain(crash);
      assertThat(beto.get("/api/me/favorites").body()).isEqualTo("[]");
      assertThat(beto.get("/api/me/cart").body()).isEqualTo("[]");

      assertThat(ana.delete("/api/me/favorites/" + crash).statusCode()).isEqualTo(204);
      assertThat(ana.delete("/api/me/cart/" + ride).statusCode()).isEqualTo(204);
      assertThat(ana.get("/api/me/favorites").body()).doesNotContain(crash).contains(ride);
      assertThat(ana.get("/api/me/cart").body()).isEqualTo("[]");
    }
  }

  @Test
  void visitorsHaveNoLists() throws Exception {
    try (Browser visitor = new Browser(port)) {
      assertThat(visitor.status("/api/me/favorites")).isEqualTo(401);
      assertThat(visitor.status("/api/me/cart")).isEqualTo(401);
      assertThat(
              visitor.json("PUT", "/api/me/cart/" + UUID.randomUUID(), null).statusCode())
          .isEqualTo(401);
    }
  }

  @Test
  void aFullCartTakesNoMore() throws Exception {
    try (Browser client = new Browser(port)) {
      client.signUp(email(), PASSWORD);
      for (int i = 0; i < 50; i++) {
        assertThat(client.json("PUT", "/api/me/cart/" + UUID.randomUUID(), null).statusCode())
            .isEqualTo(204);
      }
      assertThat(client.json("PUT", "/api/me/cart/" + UUID.randomUUID(), null).body())
          .contains("list_full");
    }
  }

  @Test
  void aDeletedAccountLeavesNothingBehind() throws Exception {
    String email = email();
    try (Browser client = new Browser(port)) {
      client.signUp(email, PASSWORD);
      client.json("PUT", "/api/me/favorites/" + UUID.randomUUID(), null);
      client.json("PUT", "/api/me/cart/" + UUID.randomUUID(), null);
      UUID id = jdbc.queryForObject(
          "select id from access.account where email = ?", UUID.class, email);
      assertThat(rows(id)).isEqualTo(2);

      assertThat(client.delete("/api/me").statusCode()).isEqualTo(204);
      assertThat(rows(id)).isZero();
    }
  }

  private int rows(UUID account) {
    return jdbc.queryForObject(
        "select count(*) from shopping.entry where account_id = ?", Integer.class, account);
  }
}
