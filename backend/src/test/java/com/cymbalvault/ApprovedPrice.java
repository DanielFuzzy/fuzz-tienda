package com.cymbalvault;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** The price that every draft needs, for tests that are about something else. */
public final class ApprovedPrice {

  private ApprovedPrice() {}

  /** For a draft of this model in the catalog, without a condition. */
  public static void forModel(MockMvc mvc, JdbcTemplate jdbc, String draft, String model)
      throws Exception {
    Map<String, Object> known =
        jdbc.queryForMap(
            """
            select f.name as maker, m.product_line, m.name, m.type, m.diameter_inches
            from collection.cymbal_model m
            join collection.manufacturer f on f.id = m.manufacturer_id where m.id = ?::uuid
            """,
            model);
    approve(
        mvc,
        draft,
        "'manufacturer':'%s','productLine':'%s','modelName':'%s','type':'%s','diameterInches':%s"
            .formatted(
                known.get("maker"),
                known.get("product_line"),
                known.get("name"),
                known.get("type"),
                known.get("diameter_inches")));
  }

  /**
   * @param cymbal the fields that name the model, and its condition if there is one
   */
  public static void approve(MockMvc mvc, String draft, String cymbal) throws Exception {
    mvc.perform(
            post("/api/draft-prices/" + draft + "/decision")
                .with(user("owner").roles("ADMIN"))
                .with(csrfCookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{'cymbal':{" + cymbal + "},'price':2000}").replace('\'', '"')))
        .andExpect(status().isOk());
  }

  /** As with cymbals that were registered when no price was needed yet. */
  public static void forget(JdbcTemplate jdbc) {
    jdbc.execute("truncate pricing.suggestion cascade");
  }
}
