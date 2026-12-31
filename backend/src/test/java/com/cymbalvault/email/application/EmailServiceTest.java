package com.cymbalvault.email.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.email.OutgoingStub;
import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmail.Recipient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class EmailServiceTest {

  private final OutgoingStub outgoing = new OutgoingStub();
  private final Recipient ana = new Recipient("ana@example.com", "Ana", "es");

  private EmailService service(String accountFrom, String orderFrom) {
    return new EmailService(
        new EmailProperties(accountFrom, orderFrom, "hola@fuzztienda.com", null, false),
        outgoing,
        "https://fuzztienda.com");
  }

  @Test
  void nothingGoesOutWithoutTheKeyOrASender() {
    assertThat(service("Fuzz Tienda <cuentas@fuzztienda.com>", null).send(welcome())).isFalse();
    outgoing.switchOn(true);
    assertThat(service(null, null).send(welcome())).isFalse();
    assertThat(service(" change-me ", null).on(ShopEmail.Kind.ACCOUNT)).isFalse();
    assertThat(outgoing.sent).isEmpty();
  }

  @Test
  void eachKindHasItsSenderAndOrdersFallBackToTheAccounts() throws Exception {
    outgoing.switchOn(true);
    EmailService both =
        service("Fuzz Tienda <cuentas@fuzztienda.com>", "Fuzz Tienda <pedidos@fuzztienda.com>");
    assertThat(both.send(welcome())).isTrue();
    assertThat(both.send(cancelled())).isTrue();
    assertThat(service("Fuzz Tienda <cuentas@fuzztienda.com>", "").send(cancelled())).isTrue();
    assertThat(outgoing.sent)
        .extracting(OutgoingStub.Sent::from)
        .containsExactly(
            "Fuzz Tienda <cuentas@fuzztienda.com>",
            "Fuzz Tienda <pedidos@fuzztienda.com>",
            "Fuzz Tienda <cuentas@fuzztienda.com>");
    assertThat(outgoing.sent.getFirst().replyTo()).isEqualTo("hola@fuzztienda.com");
    assertThat(outgoing.sent.getFirst().to()).isEqualTo("ana@example.com");
  }

  @Test
  void laterMeansAtOnceOutsideATransaction() throws Exception {
    outgoing.switchOn(true);
    service("Fuzz Tienda <cuentas@fuzztienda.com>", null).sendSoon(welcome());
    assertThat(outgoing.awaitEmail("ana@example.com", "bienvenida")).isNotNull();
  }

  @Test
  void anEmailWithoutAnAddressIsNotSent() {
    outgoing.switchOn(true);
    assertThat(
            service("Fuzz Tienda <cuentas@fuzztienda.com>", null)
                .send(new ShopEmail.AccountDeleted(new Recipient(" ", "Ana", "es"))))
        .isFalse();
    assertThat(outgoing.sent).isEmpty();
  }

  private ShopEmail welcome() {
    return new ShopEmail.Welcome(ana, "https://fuzztienda.com/cuenta/confirmar?token=x");
  }

  private ShopEmail cancelled() {
    return new ShopEmail.OrderCancelled(
        ana,
        new ShopEmail.Order(
            "1",
            List.of(new ShopEmail.Line("Ride", BigDecimal.TEN, "")),
            BigDecimal.ZERO,
            null,
            BigDecimal.TEN,
            "MXN",
            List.of(),
            ""),
        "",
        false);
  }
}
