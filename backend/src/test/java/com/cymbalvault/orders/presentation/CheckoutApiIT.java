package com.cymbalvault.orders.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.StripeStub;
import com.cymbalvault.access.Browser;
import com.cymbalvault.email.OutgoingStub;
import com.cymbalvault.orders.application.CheckoutService;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Clients buy in their own browsers, and the test plays Stripe. */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class CheckoutApiIT {

  private static final String COMPLETED = "checkout.session.completed";
  private static final String LATER = "checkout.session.async_payment_succeeded";
  private static final String BROKEN = "checkout.session.async_payment_failed";
  private static final String EXPIRED = "checkout.session.expired";
  private static final String DRAWER = "d0000000-0000-4000-8000-000000000001";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired OutboxWorker worker;
  @Autowired StripeStub stripe;
  @Autowired OutgoingStub mail;
  @Autowired CheckoutService checkout;
  @LocalServerPort int port;

  private String model;
  private Browser ana;
  private String anasEmail;

  @BeforeEach
  void setUp() throws Exception {
    jdbc.execute("truncate orders.customer_order, orders.stripe_event cascade");
    jdbc.execute("truncate sales.hold, bargaining.offer");
    jdbc.execute("truncate sales.listing cascade");
    jdbc.execute("truncate messaging.outbox");
    jdbc.execute("truncate storage.placement, storage.movement");
    jdbc.execute("truncate collection.manufacturer cascade");
    stripe.reset();
    mail.switchOn(true);
    String brand = id(send(post("/api/manufacturers"), "{'name':'Meinl'}"));
    model =
        id(
            send(
                post("/api/cymbal-models"),
                "{'manufacturerId':'%s','productLine':'HCS','name':'Ride','type':'RIDE','diameterInches':20}"
                    .formatted(brand)));
    ana = new Browser(port);
    anasEmail = signUp(ana);
  }

  @AfterEach
  void close() {
    ana.close();
    mail.switchOn(false);
  }

  @Test
  void aPaidOrderSellsItsCymbalsOnceAndLeavesTheRestOfTheCart() throws Exception {
    String ride = forSale(2500, "MXN");
    String second = forSale(1200, "MXN");
    put(ana, ride, second);
    String url = pay(ana);
    String session = session(url);

    Map<String, String> page = stripe.pages.getLast();
    assertThat(page)
        .containsEntry("mode", "payment")
        .containsEntry("ui_mode", "hosted_page")
        .containsKey("integration_identifier")
        .containsEntry("automatic_tax[enabled]", "true")
        .containsEntry("line_items[0][price_data][tax_behavior]", "inclusive")
        .containsEntry("line_items[0][price_data][product_data][tax_code]", "txcd_99999999")
        .containsEntry("customer_email", anasEmail)
        .containsEntry("adaptive_pricing[enabled]", "false")
        .containsEntry("shipping_address_collection[allowed_countries][0]", "MX")
        .containsEntry("line_items[0][price_data][currency]", "mxn")
        .containsEntry("line_items[0][price_data][product_data][name]", "Meinl HCS Ride 20″");
    assertThat(page.get("custom_text[submit][message]")).contains("envío no está incluido");
    assertThat(page.values()).contains("250000", "120000");
    String order = page.get("metadata[order_id]");
    assertThat(stripe.keys).containsExactly("order-" + order);

    // Reserved for everybody meanwhile. Coming back from Stripe's page alone proves nothing.
    assertThat(availability(ride)).isEqualTo("RESERVED");
    assertThat(JsonPath.<String>read(ana.get("/api/me/orders/" + order).body(), "$.payment"))
        .isEqualTo("OPEN");
    // Added while paying.
    String later = forSale(900, "MXN");
    put(ana, later);
    // The owner changes the price while she pays. She pays what she saw.
    jdbc.update("update sales.listing set price = 9999 where cymbal_id = ?::uuid", ride);

    stripe.pay(session);
    String event = stripe.event("evt_1", COMPLETED, session);
    assertThat(announce(event)).isEqualTo(204);
    assertThat(announce(event)).as("the same again").isEqualTo(204);
    assertThat(announce(stripe.event("evt_2", LATER, session))).isEqualTo(204);
    assertThat(announce(stripe.event("evt_3", EXPIRED, session))).as("too late").isEqualTo(204);
    worker.drain();

    String seen = ana.get("/api/me/orders/" + order).body();
    assertThat(JsonPath.<String>read(seen, "$.payment")).isEqualTo("PAID");
    assertThat(JsonPath.<String>read(seen, "$.status")).isEqualTo("CONFIRMED");
    assertThat(JsonPath.<Number>read(seen, "$.total.amount").doubleValue()).isEqualTo(3700);
    assertThat(JsonPath.<Object>read(seen, "$.shipping")).isNull();
    assertThat(JsonPath.<Number>read(seen, "$.tax").doubleValue()).isEqualTo(510.34);
    assertThat(availability(ride)).isEqualTo("SOLD");
    assertThat(ana.get("/api/me/cart").body()).contains(later).doesNotContain(ride, second);
    assertThat(
            jdbc.queryForList(
                "select price::int from sales.sale where removed_at is null order by price",
                Integer.class))
        .containsExactly(1200, 2500);
    assertThat(count("sales.hold")).isZero();

    List<OutgoingStub.Sent> toAna = orderMails(anasEmail);
    assertThat(toAna).hasSize(1);
    assertThat(toAna.getFirst().email().text())
        .contains(
            "/catalogo/pedidos/" + order,
            "por confirmar",
            "IVA incluido en el total: $510.34 MXN",
            "Calle Uno 1");
    List<OutgoingStub.Sent> toShop = orderMails(OutgoingStub.SHOP);
    assertThat(toShop).hasSize(1);
    assertThat(toShop.getFirst().email().text()).contains("/orders/" + order);

    try (Browser beto = new Browser(port)) {
      signUp(beto);
      assertThat(beto.status("/api/me/orders/" + order)).isEqualTo(404);
      assertThat(beto.get("/api/me/orders").body()).isEqualTo("[]");
      assertThat(beto.status("/api/orders/" + order)).isEqualTo(403);
    }
    assertThat(ana.get("/api/me/orders").body()).contains(order);

    mvc.perform(get("/api/orders/" + order))
        .andExpect(jsonPath("$.contact.email").value(anasEmail))
        .andExpect(jsonPath("$.delivery.phone").value("+525500000000"))
        .andExpect(jsonPath("$.paymentId").value("pi_" + session))
        .andExpect(jsonPath("$.problem").doesNotExist());
    send(
            post("/api/orders/" + order + "/shipment"),
            "{'carrier':'Estafeta','tracking':'MX-1','trackingUrl':'https://estafeta.test/MX-1'}")
        .andExpect(status().isNoContent());
    send(post("/api/orders/" + order + "/shipment"), "{'carrier':'Estafeta'}")
        .andExpect(status().isUnprocessableContent());
    worker.drain();
    assertThat(orderMails(anasEmail)).hasSize(2);
    assertThat(mail.to(anasEmail).getLast().email().text()).contains("Estafeta", "MX-1");
  }

  @Test
  void whateverIsNotSignedByStripeIsRefused() throws Exception {
    put(ana, forSale(2500, "MXN"));
    String session = session(pay(ana));
    stripe.pay(session);
    String event = stripe.event("evt_1", COMPLETED, session);

    assertThat(announce(event, null)).isEqualTo(400);
    assertThat(announce(event, "t=1,v1=00")).isEqualTo(400);
    assertThat(announce(event + " ", StripeStub.signature(event))).isEqualTo(400);
    assertThat(announce("nonsense", null)).isEqualTo(400);
    assertThat(payment(session)).isEqualTo("OPEN");
  }

  @Test
  void nothingIsLeftOutOfAChargeSilently() throws Exception {
    String fine = forSale(2500, "MXN");
    String reserved = forSale(1000, "MXN");
    String notForSale = stored();
    String gone = UUID.randomUUID().toString();
    jdbc.update("update sales.listing set status = 'RESERVED' where cymbal_id = ?::uuid", reserved);
    put(ana, fine, reserved, notForSale, gone);

    HttpResponse<String> refused = ana.json("POST", "/api/me/checkout", null);
    assertThat(refused.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<String>read(refused.body(), "$.code")).isEqualTo("cart_not_buyable");
    assertThat(JsonPath.<List<String>>read(refused.body(), "$.items[*].cymbalId"))
        .containsExactlyInAnyOrder(reserved, notForSale, gone);
    assertThat(stripe.pages).isEmpty();
    assertThat(count("sales.hold")).isZero();
    assertThat(count("orders.customer_order")).isZero();
  }

  @Test
  void currenciesAreNeverMixedNorConverted() throws Exception {
    put(ana, forSale(2500, "MXN"), forSale(150, "USD"));
    HttpResponse<String> refused = ana.json("POST", "/api/me/checkout", null);
    assertThat(refused.statusCode()).isEqualTo(422);
    assertThat(refused.body()).contains("currencies_mixed");
    assertThat(stripe.pages).isEmpty();
  }

  @Test
  void visitorsAndEmptyCartsCantPay() throws Exception {
    assertThat(ana.json("POST", "/api/me/checkout", null).body()).contains("cart_empty");
    try (Browser visitor = new Browser(port)) {
      assertThat(visitor.json("POST", "/api/me/checkout", null).statusCode()).isEqualTo(401);
      assertThat(visitor.status("/api/me/orders")).isEqualTo(401);
    }
  }

  @Test
  void ofTwoWhoWantTheSameCymbalAtOnceOneGetsIt() throws Exception {
    String wanted = forSale(2500, "MXN");
    String other = forSale(1000, "MXN");
    try (Browser beto = new Browser(port);
        var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      signUp(beto);
      put(ana, wanted, other);
      put(beto, wanted);
      Callable<Integer> anaPays = () -> ana.json("POST", "/api/me/checkout", null).statusCode();
      Callable<Integer> betoPays = () -> beto.json("POST", "/api/me/checkout", null).statusCode();
      var first = threads.submit(anaPays);
      var second = threads.submit(betoPays);
      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
    }
    assertThat(count("orders.customer_order")).isEqualTo(1);
    assertThat(stripe.pages).hasSize(1);
  }

  @Test
  void aSecondTapGoesOnWithTheSamePageAndAChangedCartGetsANewOne() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    String url = pay(ana);
    assertThat(pay(ana)).isEqualTo(url);
    assertThat(stripe.pages).hasSize(1);
    assertThat(JsonPath.<List<String>>read(ana.get("/api/me/checkout").body(), "$.openCymbals"))
        .containsExactly(ride);

    String another = forSale(800, "MXN");
    put(ana, another);
    String next = pay(ana);
    assertThat(next).isNotEqualTo(url);
    assertThat(stripe.closed).containsExactly(session(url));
    assertThat(count("sales.hold")).isEqualTo(2);

    assertThat(ana.delete("/api/me/checkout").statusCode()).isEqualTo(204);
    assertThat(availability(ride)).isEqualTo("AVAILABLE_FOR_PURCHASE");
    assertThat(ana.get("/api/me/cart").body()).contains(ride, another);
  }

  @Test
  void whoHasJustPaidIsNotChargedAgain() throws Exception {
    put(ana, forSale(2500, "MXN"));
    String session = session(pay(ana));
    // Stripe knows already, but its announcement is still on the way.
    stripe.pay(session);
    put(ana, forSale(800, "MXN"));
    assertThat(ana.json("POST", "/api/me/checkout", null).body()).contains("order_already_placed");
    assertThat(payment(session)).isEqualTo("PAID");
    assertThat(stripe.pages).hasSize(1);
  }

  @Test
  void anExpiredPageFreesTheCymbalsAndKeepsTheCart() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    String session = session(pay(ana));
    stripe.runOut(session);
    announce(stripe.event("evt_1", EXPIRED, session));
    worker.drain();
    assertThat(payment(session)).isEqualTo("EXPIRED");
    assertThat(availability(ride)).isEqualTo("AVAILABLE_FOR_PURCHASE");
    assertThat(ana.get("/api/me/cart").body()).contains(ride);
    assertThat(orderMails(anasEmail)).isEmpty();
  }

  @Test
  void cashThatComesLaterPaysTheOrder() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    String session = session(pay(ana));
    stripe.promise(session);
    String promised = stripe.event("evt_1", COMPLETED, session);
    announce(promised);
    worker.drain();
    assertThat(payment(session)).isEqualTo("PROCESSING");
    assertThat(availability(ride)).isEqualTo("RESERVED");
    assertThat(ana.get("/api/me/cart").body()).contains(ride);
    assertThat(orderMails(anasEmail)).hasSize(1);
    assertThat(orderMails(OutgoingStub.SHOP)).isEmpty();

    stripe.pay(session);
    announce(stripe.event("evt_2", LATER, session));
    // The first one again, under another id, and only now.
    announce(promised.replace("evt_1", "evt_3"));
    worker.drain();
    assertThat(payment(session)).isEqualTo("PAID");
    assertThat(availability(ride)).isEqualTo("SOLD");
    assertThat(orderMails(anasEmail)).hasSize(2);
    assertThat(orderMails(OutgoingStub.SHOP)).hasSize(1);
  }

  @Test
  void cashThatNeverComesFreesTheCymbals() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    String session = session(pay(ana));
    stripe.promise(session);
    announce(stripe.event("evt_1", COMPLETED, session));
    stripe.breakPromise(session);
    announce(stripe.event("evt_2", BROKEN, session));
    worker.drain();
    assertThat(payment(session)).isEqualTo("FAILED");
    assertThat(availability(ride)).isEqualTo("AVAILABLE_FOR_PURCHASE");
    assertThat(ana.get("/api/me/cart").body()).contains(ride);
    assertThat(mail.to(anasEmail).getLast().email().text()).contains("El pago no se completó");
  }

  @Test
  void withoutStripeNothingStaysReserved() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    stripe.down = true;
    HttpResponse<String> refused = ana.json("POST", "/api/me/checkout", null);
    assertThat(refused.statusCode()).isEqualTo(409);
    assertThat(refused.body()).contains("payment_unavailable");
    assertThat(availability(ride)).isEqualTo("AVAILABLE_FOR_PURCHASE");
    assertThat(ana.get("/api/me/cart").body()).contains(ride);
    stripe.down = false;
    assertThat(pay(ana)).isNotBlank();
  }

  @Test
  void anotherAmountThanAskedForIsNeverTakenAsPaid() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    String session = session(pay(ana));
    stripe.pay(session);
    stripe.change(session, "amount_total", 100);
    announce(stripe.event("evt_1", COMPLETED, session));
    assertThat(payment(session)).isEqualTo("OPEN");
    assertThat(availability(ride)).as("until the owner has looked").isEqualTo("RESERVED");
    mvc.perform(get("/api/orders"))
        .andExpect(jsonPath("$.mode").value("LIVE"))
        .andExpect(jsonPath("$.emails").value(true))
        .andExpect(jsonPath("$.orders[0].problem").value("AMOUNT_DIFFERS"))
        .andExpect(jsonPath("$.orders[0].paymentId").value("pi_" + session));
  }

  @Test
  void onlyWhatStripeConfirmsCountsAsRefunded() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    String session = session(pay(ana));
    stripe.pay(session);
    announce(stripe.event("evt_1", COMPLETED, session));
    String order = stripe.pages.getLast().get("metadata[order_id]");
    String payment = "pi_" + session;

    // On its way to the customer, but not there yet.
    stripe.refund("re_1", payment, 250_000, "pending");
    announce(StripeStub.moneyEvent("evt_2", "charge.refunded", "charge", payment));
    assertThat(refunded(order)).isNull();

    stripe.refund("re_1", payment, 100_000, "succeeded");
    announce(StripeStub.moneyEvent("evt_3", "refund.updated", "refund", payment));
    assertThat(refunded(order)).isEqualTo(1000.0);
    assertThat(standing(order)).isEqualTo("CONFIRMED");

    // Stripe doesn't answer, so the announcement isn't taken as done and comes again.
    stripe.refund("re_2", payment, 150_000, "succeeded");
    String rest = StripeStub.moneyEvent("evt_4", "charge.refunded", "charge", payment);
    stripe.down = true;
    assertThat(announce(rest)).isGreaterThanOrEqualTo(500);
    stripe.down = false;
    assertThat(refunded(order)).isEqualTo(1000.0);
    assertThat(announce(rest)).isEqualTo(204);
    assertThat(announce(rest)).isEqualTo(204);
    worker.drain();
    assertThat(refunded(order)).isEqualTo(2500.0);
    assertThat(standing(order)).isEqualTo("REFUNDED");
    assertThat(availability(ride)).as("only the owner knows if it comes back").isEqualTo("SOLD");
    assertThat(orderMails(anasEmail)).hasSize(2);
    send(post("/api/orders/" + order + "/shipment"), "{'carrier':'Estafeta'}")
        .andExpect(status().isUnprocessableContent());

    // Banks can refuse a refund days later.
    stripe.refund("re_2", payment, 150_000, "failed");
    announce(StripeStub.moneyEvent("evt_5", "refund.failed", "refund", payment));
    assertThat(refunded(order)).isEqualTo(1000.0);
    assertThat(standing(order)).isEqualTo("CONFIRMED");
  }

  @Test
  void theOwnerSeesADisputeAndHowItEnds() throws Exception {
    put(ana, forSale(2500, "MXN"));
    String session = session(pay(ana));
    stripe.pay(session);
    announce(stripe.event("evt_1", COMPLETED, session));
    String order = stripe.pages.getLast().get("metadata[order_id]");
    String payment = "pi_" + session;

    stripe.dispute("dp_1", payment, "needs_response");
    announce(StripeStub.moneyEvent("evt_2", "charge.dispute.created", "dispute", payment));
    mvc.perform(get("/api/orders/" + order)).andExpect(jsonPath("$.dispute").value("OPEN"));
    assertThat(ana.get("/api/me/orders/" + order).body()).doesNotContain("dispute");
    stripe.dispute("dp_1", payment, "lost");
    announce(StripeStub.moneyEvent("evt_3", "charge.dispute.closed", "dispute", payment));
    mvc.perform(get("/api/orders/" + order)).andExpect(jsonPath("$.dispute").value("LOST"));
    assertThat(refunded(order)).as("a dispute is no refund").isNull();

    // Of something else that was sold with the same account.
    assertThat(
            announce(StripeStub.moneyEvent("evt_4", "charge.refunded", "charge", "pi_elsewhere")))
        .isEqualTo(204);
  }

  private Double refunded(String order) throws Exception {
    Number amount = JsonPath.read(ana.get("/api/me/orders/" + order).body(), "$.refunded");
    return amount == null ? null : amount.doubleValue();
  }

  private String standing(String order) throws Exception {
    return JsonPath.read(ana.get("/api/me/orders/" + order).body(), "$.status");
  }

  @Test
  void aLostAnnouncementIsMadeUpFor() throws Exception {
    put(ana, forSale(2500, "MXN"));
    String paid = session(pay(ana));
    try (Browser beto = new Browser(port)) {
      signUp(beto);
      String left = forSale(800, "MXN");
      put(beto, left);
      String abandoned = session(pay(beto));
      stripe.pay(paid);
      checkout.checkOverdue();
      assertThat(payment(paid)).as("there is still time").isEqualTo("OPEN");

      jdbc.update("update orders.customer_order set checkout_expires_at = now() - interval '1 h'");
      checkout.checkOverdue();
      assertThat(payment(paid)).isEqualTo("PAID");
      assertThat(payment(abandoned)).isEqualTo("EXPIRED");
      assertThat(stripe.closed).containsExactly(abandoned);
      assertThat(availability(left)).isEqualTo("AVAILABLE_FOR_PURCHASE");
    }
  }

  @Test
  void aTrialWithTestKeysEndsOnceTheKeysAreLive() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    pay(ana);
    jdbc.update("update orders.customer_order set live = false");
    assertThat(ana.delete("/api/me/checkout").statusCode()).isEqualTo(204);
    assertThat(stripe.closed).as("these keys don't know it").isEmpty();
    assertThat(availability(ride)).isEqualTo("AVAILABLE_FOR_PURCHASE");
  }

  @Test
  void anAgreedPriceIsChargedToItsClientAndSettledOnce() throws Exception {
    String ride = forSale(3000, "MXN");
    String crash = forSale(1000, "MXN");
    String anasId =
        jdbc.queryForObject(
            "select id::text from access.account where email = ?", String.class, anasEmail);
    agree(anasId, ride, 2800);
    // Asked for less by now, so the lower price counts.
    agree(anasId, crash, 1100);
    try (Browser beto = new Browser(port)) {
      signUp(beto);
      put(beto, ride);
      pay(beto);
      assertThat(stripe.pages.getLast().values()).as("not for him").contains("300000");
      beto.delete("/api/me/checkout");
    }
    put(ana, ride, crash);
    String state = ana.get("/api/me/checkout").body();
    assertThat(JsonPath.<List<Double>>read(state, "$.ownPrices[?(@.agreed)].price.amount"))
        .containsExactly(2800.0);
    String session = session(pay(ana));
    assertThat(stripe.pages.getLast().values()).contains("280000", "100000");
    // The shop hides the price of what is reserved, but she still has to see it.
    assertThat(
            JsonPath.<List<Double>>read(
                ana.get("/api/me/checkout").body(), "$.ownPrices[*].price.amount"))
        .containsExactlyInAnyOrder(2800.0, 1000.0);

    stripe.pay(session);
    announce(stripe.event("evt_1", COMPLETED, session));
    assertThat(payment(session)).isEqualTo("PAID");
    assertThat(jdbc.queryForList("select distinct state from bargaining.offer", String.class))
        .containsExactly("BOUGHT");
  }

  private void agree(String account, String cymbal, int price) {
    jdbc.update(
        """
        insert into bargaining.offer (id, account_id, cymbal_id, cymbal_name, asked, currency, amount,
            state, agreed, created_at, answered_at, expires_at)
        values (gen_random_uuid(), ?::uuid, ?::uuid, 'Ride', 5000, 'MXN', ?, 'ACCEPTED', ?, now(),
            now(), now() + interval '7 days')
        """,
        account,
        cymbal,
        price,
        price);
  }

  @Test
  void theOwnerCantSellWhatSomebodyIsPayingFor() throws Exception {
    String ride = forSale(2500, "MXN");
    put(ana, ride);
    pay(ana);
    send(
            post("/api/cymbals/" + ride + "/sales"),
            "{'soldOn':'2026-01-10','price':1150,'currency':'MXN'}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("cymbal_in_checkout"));
  }

  @Test
  void aDeletedAccountLeavesOnlyWhatItBought() throws Exception {
    put(ana, forSale(2500, "MXN"));
    pay(ana);
    ana.delete("/api/me/checkout");
    String session = session(pay(ana));
    stripe.pay(session);
    announce(stripe.event("evt_1", COMPLETED, session));
    assertThat(ana.delete("/api/me").statusCode()).isEqualTo(204);
    assertThat(
            jdbc.queryForList(
                "select payment || ' ' || coalesce(contact_email, 'nobody')"
                    + " from orders.customer_order where account_id is null order by payment",
                String.class))
        .containsExactly("EXPIRED nobody", "PAID " + anasEmail);
  }

  private String payment(String session) {
    return jdbc.queryForObject(
        "select payment from orders.customer_order where session_id = ?", String.class, session);
  }

  private Integer count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Integer.class);
  }

  private List<OutgoingStub.Sent> orderMails(String address) throws Exception {
    return mail.to(address).stream()
        .filter(each -> (each.email().subject() + each.email().text()).contains("FT-"))
        .toList();
  }

  private static String signUp(Browser browser) throws Exception {
    String email = "buyer-" + UUID.randomUUID() + "@example.com";
    assertThat(browser.signUp(email, "a long enough secret").statusCode()).isLessThan(300);
    return email;
  }

  private static void put(Browser browser, String... cymbals) throws Exception {
    for (String each : cymbals) {
      assertThat(browser.json("PUT", "/api/me/cart/" + each, null).statusCode()).isEqualTo(204);
    }
  }

  /** Presses the button, and returns the address of the payment page. */
  private static String pay(Browser browser) throws Exception {
    HttpResponse<String> started = browser.json("POST", "/api/me/checkout", null);
    assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
    return JsonPath.read(started.body(), "$.url");
  }

  private static String session(String url) {
    return url.substring(url.lastIndexOf('/') + 1);
  }

  private int announce(String event) throws Exception {
    return announce(event, StripeStub.signature(event));
  }

  /** Without a session and without a CSRF token, as Stripe does. */
  private int announce(String event, String signature) throws Exception {
    MockHttpServletRequestBuilder request =
        post("/api/payments/stripe/webhook").contentType(MediaType.APPLICATION_JSON).content(event);
    if (signature != null) {
      request.header("Stripe-Signature", signature);
    }
    return mvc.perform(request).andReturn().getResponse().getStatus();
  }

  private String availability(String cymbal) throws Exception {
    return JsonPath.read(
        body(mvc.perform(get("/api/showroom/cymbals/" + cymbal))), "$.exhibit.availability");
  }

  private String forSale(int price, String currency) throws Exception {
    String id = stored();
    jdbc.update(
        """
        insert into sales.listing (id, cymbal_id, marketplace, provider, status, title, description,
            price, currency, category, condition, url, created_at, updated_at, version)
        values (gen_random_uuid(), ?::uuid, 'FACEBOOK', 'ZAPLISTER', 'PUBLISHED', 'Ride',
            'For buyers', ?, ?, 'Music', 'GOOD', 'https://facebook.com/item/1', now(), now(), 0)
        """,
        id,
        price,
        currency);
    return id;
  }

  private String stored() throws Exception {
    String id =
        id(
            send(
                post("/api/cymbals"),
                "{'details':{'modelId':'%s'},'sellingPrice':2000}".formatted(model)));
    Long version =
        jdbc.queryForObject("select version from storage.drawer where number = 1", Long.class);
    send(
            post("/api/cymbals/" + id + "/drawer/placement"),
            "{'drawerId':'%s','drawerVersion':%d,'compartment':3,'frontToBack':0}"
                .formatted(DRAWER, version))
        .andExpect(status().is2xxSuccessful());
    return id;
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
