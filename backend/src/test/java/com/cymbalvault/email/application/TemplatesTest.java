package com.cymbalvault.email.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmail.Line;
import com.cymbalvault.email.api.ShopEmail.Order;
import com.cymbalvault.email.api.ShopEmail.Recipient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class TemplatesTest {

  private final Templates templates = new Templates("https://fuzztienda.com/", true);
  private final Previews previews =
      new Previews(new EmailProperties(null, null, null, null, false), "https://fuzztienda.com");

  @Test
  void everyEmailIsWrittenInBothLanguagesWithTheLogoAndAPlainText() {
    assertThat(previews.names()).hasSize(18);
    for (String name : previews.names()) {
      for (String language : List.of("es", "en")) {
        Rendered email = previews.render(name, language);
        assertThat(email.subject()).as(name).isNotBlank();
        assertThat(email.html())
            .as(name)
            .startsWith("<!DOCTYPE html>")
            .contains("lang=\"" + language + "\"")
            .contains("https://fuzztienda.com/fuzz-tienda.png")
            .contains("fuzztienda.com</a>")
            .doesNotContain("%s", "%1$s", "null");
        assertThat(email.text()).as(name).contains("https://fuzztienda.com").doesNotContain("<");
      }
    }
  }

  @Test
  void spanishAndEnglishSayTheSameThing() {
    assertThat(previews.render("reset-password", "es").subject())
        .isEqualTo("Restablece tu contraseña de Fuzz Tienda");
    assertThat(previews.render("reset-password", "en").subject())
        .isEqualTo("Reset your Fuzz Tienda password");
    assertThat(previews.render("reset-password", "es").html())
        .contains("Hola, Ana:", "Elegir una contraseña nueva", "/cuenta/nueva-contrasena?token=");
    assertThat(previews.render("reset-password", "fr").html()).as("Spanish").contains("Hola");
  }

  @Test
  void anOrderShowsItsLinesShippingTotalAndAddress() {
    Rendered email = previews.render("order-placed", "es");
    assertThat(email.subject()).isEqualTo("Recibimos tu pedido FT-1042");
    assertThat(email.html())
        .contains(
            "Zildjian K Custom Dark Ride 20&quot;",
            "$6,800.00 MXN",
            "Envío",
            "$250.00 MXN",
            "$12,000.00 MXN",
            "Se envía a",
            "Apartamos tus platillos");
    assertThat(email.text()).contains("- Sabian HHX Evolution Crash 17\": $4,950.00 MXN");
    assertThat(previews.render("order-placed-paid", "en").html()).contains("We have your payment");
    assertThat(previews.render("order-shipped", "en").text())
        .contains("Estafeta", "8055 1234 5678", "Track my parcel");
    assertThat(previews.render("new-order", "es").subject())
        .isEqualTo("Nuevo pedido FT-1042 por $12,000.00 MXN");
  }

  @Test
  void unknownShippingAndOtherCurrencies() {
    Order order =
        new Order(
            "7",
            List.of(new Line("Crash", new BigDecimal("99.5"), "")),
            null,
            null,
            new BigDecimal("99.5"),
            "EUR",
            null,
            "");
    Rendered email =
        templates.render(
            new ShopEmail.OrderPlaced(new Recipient("a@example.com", "", "en"), order, true));
    assertThat(email.html()).contains("to be confirmed", "99.50 EUR", "Hello,");
    assertThat(email.html()).doesNotContain("Ships to", "See my order", "IVA");
    assertThat(Templates.money(new BigDecimal("1234.5"), "mxn", false)).isEqualTo("$1,234.50 MXN");
  }

  @Test
  void whatPeopleTypedCannotBecomeMarkup() {
    Rendered email =
        templates.render(
            new ShopEmail.Welcome(
                new Recipient("a@example.com", "<script>alert(1)</script>", "es"),
                "https://fuzztienda.com/cuenta/confirmar?token=a&b='c'"));
    assertThat(email.html())
        .doesNotContain("<script>")
        .contains("&lt;script&gt;", "token=a&amp;b=&#39;c&#39;");
  }

  @Test
  void onlyWebAddressesBecomeLinks() {
    assertThatThrownBy(() ->
            templates.render(
                new ShopEmail.ConfirmAddress(
                    new Recipient("a@example.com", "Ana", "es"), "javascript:alert(1)")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void repliesAreOfferedOnlyWhenSomebodyReadsThem() {
    Recipient ana = new Recipient("a@example.com", "Ana", "es");
    assertThat(templates.render(new ShopEmail.AccountDeleted(ana)).text())
        .contains("Contesta este correo");
    assertThat(
            new Templates("https://fuzztienda.com", false)
                .render(new ShopEmail.AccountDeleted(ana))
                .text())
        .doesNotContain("Contesta");
  }

  @Test
  void offersNameTheCymbalThePricesAndTheLastDay() {
    Rendered received = previews.render("offer-received", "es");
    assertThat(received.subject())
        .isEqualTo("Nueva oferta de $2,800.00 MXN por Zildjian A Custom Crash 18\"");
    assertThat(received.html())
        .contains("Ana Pérez (ana@example.com)", "$3,000.00 MXN", "7 de enero de 2027")
        .contains("¿Lo dejas en 2,800?", "Contestar la oferta")
        .contains("por una oferta en Fuzz Tienda");
    assertThat(previews.render("offer-countered", "es").html())
        .contains("Te proponemos $2,900.00 MXN.", "Te lo dejo en 2,900 con envío.");
    assertThat(previews.render("offer-accepted", "en").subject())
        .isEqualTo("We accepted your offer for Zildjian A Custom Crash 18\"");
    assertThat(previews.render("offer-accepted", "en").text())
        .contains("$2,800.00 MXN", "January 7, 2027", "/catalogo/ofertas")
        .doesNotContain("Message from the shop");
  }
}
