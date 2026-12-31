package com.cymbalvault.aiingestion.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.IntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class WeightSuggestionApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired AiServiceStub ai;

  /** Its own for each test, because answers are remembered. */
  private String line;

  @BeforeEach
  void setUp() {
    jdbc.execute("truncate collection.manufacturer cascade");
    ai.reset();
    line = "Line " + UUID.randomUUID();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aPublishedWeightIsSuggestedWithItsSource() throws Exception {
    ai.pages = List.of("https://maker.test/crash");
    ai.weights =
        """
        {"weights":[{"grams":1480,"url":"https://maker.test/crash"}],"thickness":"THIN","alloy":""}
        """;
    ask("CRASH", "18")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.searched").value(true))
        .andExpect(jsonPath("$.estimate.basis").value("PUBLISHED"))
        .andExpect(jsonPath("$.estimate.likely").value(1480))
        .andExpect(jsonPath("$.estimate.marginPercent").value(10))
        .andExpect(jsonPath("$.estimate.sources[0].url").value("https://maker.test/crash"));
    // The next one of the model needs no second search.
    ask("CRASH", "18.0").andExpect(jsonPath("$.estimate.likely").value(1480));
    assertThat(ai.searches).hasSize(1);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void withoutAPublishedWeightItIsCalculatedFromTheThicknessThatWasFound() throws Exception {
    ai.weights = "{\"weights\":[],\"thickness\":\"THIN\",\"alloy\":\"\"}";
    ask("CRASH", "18")
        .andExpect(jsonPath("$.searched").value(true))
        .andExpect(jsonPath("$.estimate.basis").value("CALCULATED"))
        .andExpect(jsonPath("$.estimate.thickness").value("THIN"))
        .andExpect(jsonPath("$.estimate.likely").value(1240));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aFailedSearchStillGivesAnEstimateAndIsTriedAgain() throws Exception {
    ai.searchStatus = 503;
    ask("CRASH", "18")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.searched").value(false))
        .andExpect(jsonPath("$.estimate.basis").value("CALCULATED"));
    ai.searchStatus = 200;
    ask("CRASH", "18").andExpect(jsonPath("$.searched").value(true));
    assertThat(ai.searches).hasSize(2);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void nothingIsMadeUpForAGong() throws Exception {
    ask("GONG", "30")
        .andExpect(jsonPath("$.searched").value(true))
        .andExpect(jsonPath("$.estimate").doesNotExist());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void impossibleValuesAreNotSearched() throws Exception {
    ask("CRASH", "2").andExpect(jsonPath("$.code").value("value_invalid"));
    ask("SPOON", "18").andExpect(jsonPath("$.code").value("value_invalid"));
    ask("CRASH", "").andExpect(status().isBadRequest());
    assertThat(ai.searches).isEmpty();
  }

  @Test
  void isOnlyForTheOwner() throws Exception {
    ask("CRASH", "18").andExpect(status().isUnauthorized());
    assertThat(ai.searches).isEmpty();
  }

  private ResultActions ask(String type, String inches) throws Exception {
    return mvc.perform(
        post("/api/weight-suggestions")
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"manufacturer":"Paiste","productLine":"%s","name":"Crash","type":"%s",
                 "diameterInches":"%s"}
                """
                    .formatted(line, type, inches)));
  }
}
