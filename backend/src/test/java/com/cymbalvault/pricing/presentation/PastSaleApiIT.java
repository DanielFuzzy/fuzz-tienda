package com.cymbalvault.pricing.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.ApprovedPrice;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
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
class PastSaleApiIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;

  private String model;

  @BeforeEach
  void setUp() throws Exception {
    jdbc.execute("truncate pricing.expense, pricing.market_rules, pricing.comparable");
    jdbc.execute("truncate pricing.suggestion cascade");
    jdbc.execute("truncate pricing.past_sale");
    jdbc.execute("truncate sales.listing, sales.sale cascade");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    String brand = id(send(post("/api/manufacturers"), "{'name':'Meinl'}"));
    model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'HCS','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)));
  }

  @Test
  void approvedSalesOfAModelGiveItsCymbalsAPrice() throws Exception {
    String cymbal =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
    ApprovedPrice.forget(jdbc);
    worker.drain();
    // Written a little differently, it is still the same model.
    save("a|1", "meinl", "2023-05-01", "2300", null).andExpect(status().isCreated());
    String second =
        id(save("a|2", "Meinl", "2024-01-05", "2500", "1200").andExpect(status().isCreated()));
    assertThat(jdbc.queryForObject("select count(*) from collection.cymbal_model", Long.class))
        .isEqualTo(1);
    worker.drain();
    String mexico = "$[?(@.currency=='MXN')].suggestion";
    waiting()
        .andExpect(jsonPath(mexico + ".price").value(2400.0))
        .andExpect(jsonPath(mexico + ".evidence.length()").value(2));

    mvc.perform(get("/api/past-sales"))
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].sale.paid").value(1200))
        .andExpect(jsonPath("$[0].currency").value("MXN"))
        .andExpect(jsonPath("$[0].sale.sourceRow").value("a|2"));
    // Nothing of it is in the collection or among the sales of the vault.
    assertThat(jdbc.queryForObject("select count(*) from collection.cymbal_asset", Long.class))
        .isEqualTo(1);
    assertThat(jdbc.queryForObject("select count(*) from sales.sale", Long.class)).isZero();

    code(save("a|2", "Meinl", "2024-01-05", "2500", null), 409, "past_sale_exists");
    mvc.perform(delete("/api/past-sales/" + second).with(csrfCookie()))
        .andExpect(status().isNoContent());
    save("a|2", "Meinl", "2024-01-05", "2500", null).andExpect(status().isCreated());

    send(
            post("/api/cymbals/" + cymbal + "/sales"),
            "{'soldOn':'2026-03-01','price':1500,'currency':'MXN'}")
        .andExpect(status().isCreated());
    code(save("a|3", "Meinl", "2026-03-01", "1500", null), 409, "sale_recorded");
  }

  @Test
  void whatCannotBeTrueIsRefused() throws Exception {
    code(save("b|1", "Meinl", "2024-01-05", "0", null), 422, "price_zero");
    code(save("b|1", "Meinl", "2024-01-05", "2500", "0"), 422, "price_zero");
    code(save("b|1", "Meinl", "2020-01-05", "2500", null), 422, "sold_before_bought");
    // A refused sale leaves no model behind either.
    code(save("b|1", "Nobody", "2020-01-05", "2500", null), 422, "sold_before_bought");
    assertThat(jdbc.queryForObject("select count(*) from collection.manufacturer", Long.class))
        .isEqualTo(1);
  }

  @Test
  void visitorsSeeNoneOfIt() throws Exception {
    mvc.perform(get("/api/past-sales").with(anonymous())).andExpect(status().isUnauthorized());
  }

  private ResultActions save(String row, String brand, String soldOn, String price, String paid)
      throws Exception {
    return send(
        post("/api/past-sales"),
        """
        {'manufacturer':'%s','productLine':'hcs','modelName':'Ride','type':'RIDE',
         'diameterInches':20,'title':'Ride Meinl HCS 20','sourceRow':'%s','market':'MEXICO',
         'soldOn':'%s','price':%s,'boughtOn':'2022-01-02','paid':%s}
        """
            .formatted(brand, row, soldOn, price, paid));
  }

  private static void code(ResultActions result, int status, String code) throws Exception {
    result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
  }

  private ResultActions waiting() throws Exception {
    return mvc.perform(get("/api/price-suggestions/waiting")).andExpect(status().isOk());
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String id(ResultActions result) throws Exception {
    return JsonPath.read(body(result.andExpect(status().isCreated())), "$.id");
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
