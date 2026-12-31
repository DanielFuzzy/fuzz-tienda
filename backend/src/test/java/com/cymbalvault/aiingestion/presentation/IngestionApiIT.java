package com.cymbalvault.aiingestion.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.ApprovedPrice;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.aiingestion.api.IngestionConfirmed;
import com.cymbalvault.collection.api.CymbalRegistered;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class IngestionApiIT {

  private static final byte[] PDF =
      "%PDF-1.7 a receipt from the shop".getBytes(StandardCharsets.US_ASCII);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;
  @Autowired OutboxWorker worker;
  @Autowired AiServiceStub ai;

  private String model;
  private String draft;

  @BeforeEach
  void setUp() throws Exception {
    jdbc.execute("truncate aiingestion.session cascade");
    jdbc.execute("truncate acquisition.record, currency.setting, currency.rate cascade");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    ai.reset();
    String brand = read(send(post("/api/manufacturers"), "{'name':'Paiste'}"), "$.id");
    model =
        read(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'2002','name':'Crash','type':'CRASH','diameterInches':18}"
                    .formatted(brand)),
            "$.id");
    draft = read(send(post("/api/ingestions"), ""), "$.id");
    ApprovedPrice.forModel(mvc, jdbc, draft, model);
  }

  @Test
  void suggestionsAreReviewedBeforeAnythingIsSaved() throws Exception {
    byte[] picture = new ClassPathResource("media/plain.png").getContentAsByteArray();
    String photo = upload("PHOTO", "bell.png", "image/png", picture);
    String receipt = upload("EVIDENCE", "receipt.pdf", "application/pdf", PDF);
    assertCode(analyze("null"), 409, "files_not_ready");
    worker.drain();
    ai.answer =
        """
        {"findings":[
          {"field":"FINISH","value":"Brilliant","confidence":"MEDIUM","file":1,"evidence":"Shiny"},
          {"field":"FINISH","value":"Brilliant","confidence":"LOW","file":1,"evidence":"Again"},
          {"field":"PRICE","value":"250.00","confidence":"HIGH","file":2,"evidence":"Total 250"},
          {"field":"DEFECT","value":"CRACK","confidence":"LOW","file":1,"evidence":"Maybe a line"},
          {"field":"DIAMETER_INCHES","value":"huge","confidence":"HIGH","file":1,"evidence":"No"},
          {"field":"SELLER","value":"Nobody","confidence":"HIGH","file":9,"evidence":"No file"}]}
        """;
    analyze("null").andExpect(status().isAccepted());
    assertCode(analyze("null"), 409, "analysis_running");
    worker.drain();

    String session =
        body(
            session()
                .andExpect(jsonPath("$.status").value("ANALYZED"))
                .andExpect(jsonPath("$.analyzedBy").value("OpenAI"))
                .andExpect(jsonPath("$.proposals.length()").value(3))
                .andExpect(jsonPath("$.proposals[0].mediaId").value(photo))
                .andExpect(jsonPath("$.proposals[1].value").value("250"))
                .andExpect(jsonPath("$.proposals[1].mediaId").value(receipt))
                .andExpect(jsonPath("$.proposals[2].review").value("PROPOSED")));
    assertThat(ai.requests).hasSize(1);
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
    assertThat(events.stream(CymbalRegistered.class)).isEmpty();

    String cymbal =
        read(
            confirm(
                "'finish':'Traditional'",
                "{'source':'LOCAL_SHOP','currency':'EUR','price':250}",
                "{'proposalId':'%s','finalValue':'Traditional'},{'proposalId':'%s','finalValue':'250'},{'proposalId':'%s'}"
                    .formatted(
                        JsonPath.read(session, "$.proposals[0].id"),
                        JsonPath.read(session, "$.proposals[1].id"),
                        JsonPath.read(session, "$.proposals[2].id"))),
            "$.cymbalId");

    session()
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.cymbalId").value(cymbal))
        .andExpect(jsonPath("$.proposals[0].review").value("EDITED"))
        .andExpect(jsonPath("$.proposals[0].value").value("Brilliant"))
        .andExpect(jsonPath("$.proposals[1].review").value("ACCEPTED"))
        .andExpect(jsonPath("$.proposals[2].review").value("REJECTED"));
    mvc.perform(get("/api/cymbals/" + cymbal)).andExpect(jsonPath("$.finish").value("Traditional"));
    mvc.perform(get("/api/cymbals/" + cymbal + "/media"))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].cover").value(true));
    String purchase = read(mvc.perform(get("/api/cymbals/" + cymbal + "/acquisitions")), "$[0].id");
    mvc.perform(get("/api/acquisitions/" + purchase + "/evidence"))
        .andExpect(jsonPath("$[0].id").value(receipt));
    assertThat(events.stream(IngestionConfirmed.class)).hasSize(1);
    assertCode(confirm("'notes':null", "null", ""), 409, "ingestion_finished");
  }

  @Test
  void scanPicksTheMainPictureUnlessTheOwnerDid() throws Exception {
    byte[] picture = new ClassPathResource("media/plain.png").getContentAsByteArray();
    upload("PHOTO", "blurry.png", "image/png", picture);
    String best = upload("PHOTO", "whole.png", "image/png", picture);
    worker.drain();
    files().andExpect(jsonPath("$[0].cover").value(true));
    ai.answer = "{\"findings\":[],\"mainPhoto\":2}";
    analyze("null").andExpect(status().isAccepted());
    worker.drain();
    files()
        .andExpect(jsonPath("$[1].id").value(best))
        .andExpect(jsonPath("$[1].cover").value(true));

    String first = read(files(), "$[0].id");
    send(post("/api/media/" + first + "/cover"), "").andExpect(status().isNoContent());
    analyze("null").andExpect(status().isAccepted());
    worker.drain();
    files().andExpect(jsonPath("$[0].cover").value(true));

    String cymbal = read(confirm("'notes':null", "null", ""), "$.cymbalId");
    mvc.perform(get("/api/cymbals/" + cymbal + "/media"))
        .andExpect(jsonPath("$[?(@.cover == true)].id").value(first));
  }

  @Test
  void whatWasTypedIsKeptUntilTheDraftIsFinished() throws Exception {
    session().andExpect(jsonPath("$.form").isEmpty());
    keepForm("half a form").andExpect(status().isNoContent());
    session().andExpect(jsonPath("$.form").value("half a form"));
    keepForm("x".repeat(60_001)).andExpect(status().isBadRequest());
    upload(
        "PHOTO",
        "whole.png",
        "image/png",
        new ClassPathResource("media/plain.png").getContentAsByteArray());
    worker.drain();
    confirm("'notes':null", "null", "").andExpect(status().isCreated());
    session().andExpect(jsonPath("$.form").isEmpty());
    assertCode(keepForm("too late"), 409, "ingestion_finished");
  }

  @Test
  void theInterfaceLanguageReachesTheProviderAndTheFieldChecks() throws Exception {
    ai.answer = "{\"findings\":[],\"mainPhoto\":0}";
    send(
            post("/api/ingestions/" + draft + "/analysis").header("Accept-Language", "es"),
            "{'text':'Platillo en venta'}")
        .andExpect(status().isAccepted());
    worker.drain();
    assertThat(ai.requests.getFirst()).contains("in Spanish");

    send(post("/api/manufacturers").header("Accept-Language", "es"), "{'name':''}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].message").value("no debe estar vacío"));
  }

  private ResultActions keepForm(String form) throws Exception {
    return send(put("/api/ingestions/" + draft + "/form"), "{'form':'" + form + "'}");
  }

  private ResultActions files() throws Exception {
    return mvc.perform(get("/api/ingestions/" + draft + "/files"));
  }

  @Test
  void confirmationIsAllOrNothing() throws Exception {
    upload("EVIDENCE", "receipt.pdf", "application/pdf", PDF);
    assertCode(confirm("'notes':null", "null", ""), 422, "photo_required");
    upload(
        "PHOTO",
        "whole.png",
        "image/png",
        new ClassPathResource("media/plain.png").getContentAsByteArray());
    assertCode(confirm("'notes':null", "null", ""), 422, "evidence_needs_acquisition");
    assertCode(
        confirm("'notes':null", "{'source':'EBAY','price':5}", ""), 422, "currency_required");
    assertCode(confirm("'notes':null", "{'source':'MOON'}", ""), 422, "choice_unknown");
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
    mvc.perform(get("/api/ingestions"))
        .andExpect(jsonPath("$.drafts[0].id").value(draft))
        .andExpect(jsonPath("$.drafts[0].files").value(2))
        .andExpect(jsonPath("$.analyst.available").value(true));
  }

  @Test
  void providerFailuresLeaveTheDraftUsable() throws Exception {
    assertCode(analyze("null"), 422, "nothing_to_analyze");
    ai.status = 401;
    analyze("'Crash for sale'").andExpect(status().isAccepted());
    worker.drain();
    session()
        .andExpect(jsonPath("$.status").value("OPEN"))
        .andExpect(jsonPath("$.text").value("Crash for sale"))
        .andExpect(
            jsonPath("$.failure")
                .value("OpenAI did not accept the API key. Check the setup of the vault"));
    assertThat(ai.requests).as("a refused key is not tried again").hasSize(1);

    ai.status = 503;
    analyze("'Crash for sale'").andExpect(status().isAccepted());
    for (int attempt = 0; attempt < 5; attempt++) {
      session().andExpect(jsonPath("$.status").value("ANALYZING"));
      jdbc.update("update messaging.outbox set available_at = now() - interval '1 second'");
      worker.drain();
    }
    session()
        .andExpect(jsonPath("$.status").value("OPEN"))
        .andExpect(jsonPath("$.failure").value("OpenAI could not be reached. Try again later"));
    upload(
        "PHOTO",
        "whole.png",
        "image/png",
        new ClassPathResource("media/plain.png").getContentAsByteArray());
    worker.drain();
    confirm("'notes':null", "null", "").andExpect(status().isCreated());
  }

  @Test
  void resultOfADiscardedDraftIsIgnored() throws Exception {
    upload("EVIDENCE", "receipt.pdf", "application/pdf", PDF);
    analyze("null").andExpect(status().isAccepted());
    send(delete("/api/ingestions/" + draft), "").andExpect(status().isNoContent());
    worker.drain();
    assertThat(ai.requests).isEmpty();
    session().andExpect(jsonPath("$.status").value("DISCARDED"));
    mvc.perform(get("/api/ingestions")).andExpect(jsonPath("$.drafts").isEmpty());
    mvc.perform(get("/api/ingestions/" + draft + "/files")).andExpect(jsonPath("$").isEmpty());
  }

  private String upload(String kind, String name, String type, byte[] content) throws Exception {
    String permission =
        body(
            send(
                    post("/api/ingestions/" + draft + "/files"),
                    "{'kind':'%s','fileName':'%s','contentType':'%s','sizeBytes':%d}"
                        .formatted(kind, name, type, content.length))
                .andExpect(status().isCreated()));
    try (HttpClient browser = HttpClient.newHttpClient()) {
      browser.send(
          HttpRequest.newBuilder(URI.create(JsonPath.read(permission, "$.uploadUrl")))
              .header("Content-Type", type)
              .PUT(BodyPublishers.ofByteArray(content))
              .build(),
          BodyHandlers.discarding());
    }
    String id = JsonPath.read(permission, "$.id");
    send(post("/api/media/" + id + "/completion"), "").andExpect(status().isNoContent());
    return id;
  }

  private ResultActions analyze(String text) throws Exception {
    return send(post("/api/ingestions/" + draft + "/analysis"), "{'text':" + text + "}");
  }

  private ResultActions session() throws Exception {
    return mvc.perform(get("/api/ingestions/" + draft));
  }

  private ResultActions confirm(String details, String acquisition, String decisions)
      throws Exception {
    return send(
        post("/api/ingestions/" + draft + "/confirmation"),
        "{'details':{'modelId':'%s',%s},'acquisition':%s,'decisions':[%s]}"
            .formatted(model, details, acquisition, decisions));
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static void assertCode(ResultActions result, int status, String code) throws Exception {
    result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
  }

  private static String read(ResultActions result, String path) throws Exception {
    return JsonPath.read(body(result.andExpect(status().is2xxSuccessful())), path);
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
