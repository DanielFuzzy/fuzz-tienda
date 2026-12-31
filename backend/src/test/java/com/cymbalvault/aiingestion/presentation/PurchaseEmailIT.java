package com.cymbalvault.aiingestion.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.AiServiceStub;
import com.cymbalvault.ApprovedPrice;
import com.cymbalvault.IntegrationTest;
import com.cymbalvault.MailServiceStub;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
@WithMockUser(roles = "ADMIN")
class PurchaseEmailIT {

  private static final byte[] PDF =
      "%PDF-1.7 a receipt from the shop".getBytes(StandardCharsets.US_ASCII);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired AiServiceStub ai;
  @Autowired MailServiceStub mail;

  @BeforeEach
  void setUp() {
    jdbc.execute("truncate aiingestion.session cascade");
    jdbc.execute("truncate aiingestion.received_email");
    jdbc.execute("truncate media.asset cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate collection.manufacturer cascade");
    jdbc.execute("truncate acquisition.record, sales.listing cascade");
    ai.reset();
    mail.reset();
  }

  @Test
  void becomesADraftWithItsFilesAndSuggestions() throws Exception {
    byte[] photo = new ClassPathResource("media/sideways.jpg").getContentAsByteArray();
    mail.html = "<p>Order number: 14-12345-67890</p><p>Item price: US $310.00</p>";
    mail.attach("cymbal.jpg", photo, false);
    mail.attach("receipt.pdf", PDF, false);
    mail.attach("logo.png", new byte[500], true);
    mail.attach("invite.ics", new byte[500], false);
    ai.answer =
        """
        {"findings":[
          {"field":"PRICE","value":"310.00","confidence":"HIGH","file":0,"evidence":"US $310.00"},
          {"field":"ORDER_NUMBER","value":"14-12345-67890","confidence":"HIGH","file":0,
           "evidence":"Order number"}],"mainPhoto":1}
        """;
    announce("mail-1").andExpect(status().isNoContent());
    // The service repeats an announcement when it is not sure that it arrived.
    announce("mail-1").andExpect(status().isNoContent());
    assertThat(mail.requests).as("reading happens in the background").isEmpty();
    worker.drain();

    String overview =
        body(
            mvc.perform(get("/api/ingestions"))
                .andExpect(jsonPath("$.drafts.length()").value(1))
                .andExpect(jsonPath("$.drafts[0].subject").value("Fwd: Order confirmed"))
                .andExpect(jsonPath("$.drafts[0].files").value(2))
                .andExpect(jsonPath("$.mailbox.available").value(true))
                .andExpect(jsonPath("$.mailbox.address").value("purchases@vault.test"))
                .andExpect(jsonPath("$.mailbox.approvedSenders[1]").value("@ebay.test"))
                .andExpect(jsonPath("$.mailbox.ignored").isEmpty()));
    String draft = JsonPath.read(overview, "$.drafts[0].id");
    mvc.perform(get("/api/ingestions/" + draft))
        .andExpect(jsonPath("$.status").value("ANALYZED"))
        .andExpect(
            jsonPath("$.text")
                .value(
                    "Fwd: Order confirmed\n\nOrder number: 14-12345-67890\nItem price: US $310.00"))
        .andExpect(jsonPath("$.email.sender").value("ana@example.com"))
        .andExpect(jsonPath("$.email.orderNumber").value("14-12345-67890"))
        .andExpect(jsonPath("$.email.leftOut").value(1))
        .andExpect(jsonPath("$.email.sameOrder").isEmpty())
        .andExpect(jsonPath("$.proposals.length()").value(2));
    mvc.perform(get("/api/ingestions/" + draft + "/files"))
        .andExpect(jsonPath("$[?(@.fileName == 'cymbal.jpg')].kind").value("PHOTO"))
        .andExpect(jsonPath("$[?(@.fileName == 'cymbal.jpg')].status").value("READY"))
        .andExpect(jsonPath("$[?(@.fileName == 'receipt.pdf')].kind").value("EVIDENCE"));
    assertThat(ai.requests).hasSize(1);
    assertThat(mail.requests)
        .filteredOn(request -> !request.startsWith("/files/"))
        .allMatch(request -> request.endsWith(" Bearer test-key"));
    assertThat(mail.requests)
        .as("the key only goes to the API")
        .filteredOn(request -> request.startsWith("/files/"))
        .isNotEmpty()
        .allMatch(request -> request.endsWith(" null"));
    mvc.perform(get("/api/cymbals")).andExpect(jsonPath("$.total").value(0));
  }

  @Test
  void pointsOutAnotherEmailAboutTheSameOrder() throws Exception {
    mail.html = "Order number: 14-12345-67890";
    receive("mail-1");
    mail.subject = "Fwd: Shipped";
    receive("mail-2");
    String drafts = body(mvc.perform(get("/api/ingestions")));
    String newest = JsonPath.read(drafts, "$.drafts[0].id");
    String oldest = JsonPath.read(drafts, "$.drafts[1].id");
    mvc.perform(get("/api/ingestions/" + newest))
        .andExpect(jsonPath("$.email.subject").value("Fwd: Shipped"))
        .andExpect(jsonPath("$.email.sameOrder.length()").value(1))
        .andExpect(jsonPath("$.email.sameOrder[0].draftId").value(oldest))
        .andExpect(jsonPath("$.email.sameOrder[0].cymbalId").isEmpty());
    mvc.perform(delete("/api/ingestions/" + oldest).with(csrfCookie()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/ingestions/" + newest))
        .andExpect(jsonPath("$.email.sameOrder").isEmpty());
  }

  @Test
  void isForSaleBeforeItArrivesAndALaterEmailBringsNews() throws Exception {
    mail.html = "Order number: 14-12345-67890";
    mail.attach(
        "cymbal.jpg", new ClassPathResource("media/sideways.jpg").getContentAsByteArray(), false);
    receive("mail-1");
    String first = JsonPath.read(body(mvc.perform(get("/api/ingestions"))), "$.drafts[0].id");
    String brand = JsonPath.read(create("/api/manufacturers", "{'name':'Paiste'}"), "$.id");
    String model =
        JsonPath.read(
            create(
                "/api/cymbal-models",
                "{'manufacturerId':'%s','productLine':'2002','name':'Crash','type':'CRASH','diameterInches':18}"
                    .formatted(brand)),
            "$.id");
    ApprovedPrice.forModel(mvc, jdbc, first, model);
    String confirmed =
        create(
            "/api/ingestions/" + first + "/confirmation",
            "{'details':{'modelId':'%s'},'acquisition':{'source':'EBAY','delivery':{'shipped':false,'expectedBy':'2099-01-07'}},'decisions':[],'prepareListing':true}"
                .formatted(model));
    String cymbal = JsonPath.read(confirmed, "$.cymbalId");
    String listing = JsonPath.read(confirmed, "$.listingId");
    mvc.perform(get("/api/listings/" + listing))
        .andExpect(jsonPath("$.listing.status").value("DRAFT"))
        .andExpect(jsonPath("$.listing.arrival.expectedBy").value("2099-01-07"));

    mail.subject = "Fwd: Shipped";
    ai.answer =
        """
        {"findings":[
          {"field":"EXPECTED_BY","value":"2099-01-09","confidence":"HIGH","file":0,"evidence":"By"},
          {"field":"CARRIER","value":"DHL","confidence":"HIGH","file":0,"evidence":"DHL"},
          {"field":"TRACKING_NUMBER","value":"JD01","confidence":"HIGH","file":0,"evidence":"No."}],
         "mainPhoto":0}
        """;
    receive("mail-2");
    String second = JsonPath.read(body(mvc.perform(get("/api/ingestions"))), "$.drafts[0].id");
    String news = "/api/ingestions/" + second + "/delivery-news";
    own(news, "{'cymbalId':'%s'}".formatted(second))
        .andExpect(jsonPath("$.code").value("other_order"));
    own(news, "{'cymbalId':'%s'}".formatted(cymbal)).andExpect(status().isNoContent());

    mvc.perform(get("/api/deliveries"))
        .andExpect(jsonPath("$[0].delivery.status").value("SHIPPED"))
        .andExpect(jsonPath("$[0].delivery.expectedBy").value("2099-01-09"))
        .andExpect(jsonPath("$[0].delivery.trackingNumber").value("JD01"));
    mvc.perform(get("/api/ingestions")).andExpect(jsonPath("$.drafts").isEmpty());
    mvc.perform(get("/api/listings/" + listing))
        .andExpect(jsonPath("$.listing.arrival.noteCurrent").value(false));
  }

  private String create(String path, String json) throws Exception {
    return own(path, json)
        .andExpect(status().isCreated())
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  private ResultActions own(String path, String json) throws Exception {
    return mvc.perform(
        post(path)
            .with(csrfCookie())
            .contentType("application/json")
            .content(json.replace('\'', '"')));
  }

  @Test
  void ignoresEverybodyElseButSaysSo() throws Exception {
    mail.from = "\"ana@example.com\" <evil@evil.test>";
    receive("mail-1");
    mail.from = "ana@example.com";
    mail.dmarc = "fail";
    receive("mail-2");
    mvc.perform(get("/api/ingestions"))
        .andExpect(jsonPath("$.drafts").isEmpty())
        .andExpect(jsonPath("$.mailbox.ignored[0].sender").value("ana@example.com"))
        .andExpect(jsonPath("$.mailbox.ignored[0].reason").value("SENDER_NOT_VERIFIED"))
        .andExpect(jsonPath("$.mailbox.ignored[1].sender").value("evil@evil.test"))
        .andExpect(jsonPath("$.mailbox.ignored[1].reason").value("SENDER_NOT_APPROVED"));
    assertThat(ai.requests).isEmpty();
  }

  @Test
  void believesOnlySignedAnnouncements() throws Exception {
    String body = notice("email.received", "mail-1");
    mvc.perform(post("/api/mail/received").with(anonymous()).content(body))
        .andExpect(status().isUnauthorized());
    send(body + " ", MailServiceStub.sign(body, now())).andExpect(status().isUnauthorized());
    send(body, MailServiceStub.sign(body, now() - 600)).andExpect(status().isUnauthorized());
    String large = body + " ".repeat(300_000);
    send(large, MailServiceStub.sign(large, now())).andExpect(status().isContentTooLarge());
    String other = notice("email.sent", "mail-1");
    send(other, MailServiceStub.sign(other, now())).andExpect(status().isNoContent());
    String odd = notice("email.received", "../domains");
    send(odd, MailServiceStub.sign(odd, now())).andExpect(status().isNoContent());
    assertThat(jdbc.queryForObject("select count(*) from aiingestion.received_email", Long.class))
        .isZero();
  }

  @Test
  void saysWhenAnEmailCouldNotBeRead() throws Exception {
    mail.status = 401;
    receive("mail-1");
    assertThat(mail.requests).as("a refused key is not tried again").hasSize(1);
    mail.status = 500;
    announce("mail-2");
    for (int attempt = 0; attempt < 6; attempt++) {
      jdbc.update("update messaging.outbox set available_at = now() - interval '1 second'");
      worker.drain();
    }
    mvc.perform(get("/api/ingestions"))
        .andExpect(jsonPath("$.mailbox.ignored[0].reason").value("NOT_FETCHED"))
        .andExpect(jsonPath("$.mailbox.ignored[1].reason").value("ACCESS_REFUSED"));
  }

  @Test
  void anAttemptThatWasInterruptedLeavesNoSecondFile() throws Exception {
    mail.attach("receipt.pdf", PDF, false);
    receive("mail-1");
    jdbc.execute("truncate aiingestion.session cascade");
    jdbc.update("update aiingestion.received_email set outcome = 'WAITING'");
    jdbc.update(
        """
        insert into messaging.outbox (id, topic, subject_id, created_at, available_at)
        select gen_random_uuid(), 'aiingestion.receive-email', id, now(), now() - interval '1 minute'
        from aiingestion.received_email
        """);
    worker.drain();
    mvc.perform(get("/api/ingestions")).andExpect(jsonPath("$.drafts[0].files").value(1));
  }

  private void receive(String emailId) throws Exception {
    announce(emailId).andExpect(status().isNoContent());
    worker.drain();
  }

  private ResultActions announce(String emailId) throws Exception {
    String body = notice("email.received", emailId);
    return send(body, MailServiceStub.sign(body, now()));
  }

  /** Without a session or a CSRF token, as the service sends it. */
  private ResultActions send(String body, Map<String, String> signature) throws Exception {
    HttpHeaders headers = new HttpHeaders();
    signature.forEach(headers::add);
    return mvc.perform(
        post("/api/mail/received")
            .with(anonymous())
            .headers(headers)
            .contentType("application/json")
            .content(body));
  }

  private static String notice(String type, String emailId) {
    return "{\"type\":\"%s\",\"data\":{\"email_id\":\"%s\",\"from\":\"a@b.test\"}}"
        .formatted(type, emailId);
  }

  private static long now() {
    return Instant.now().getEpochSecond();
  }

  private static String body(ResultActions result) throws Exception {
    return result
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }
}
