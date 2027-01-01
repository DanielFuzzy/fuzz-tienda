package com.cymbalvault.email.application;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmail.Line;
import com.cymbalvault.email.api.ShopEmail.Order;
import com.cymbalvault.email.api.ShopEmail.Recipient;
import com.cymbalvault.shared.domain.NotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Every email with made-up contents, so that admins can see them before anything is sent. The links
 * lead to the pages they would open, with tokens that do nothing.
 */
@Service
public class Previews {

  private final Templates templates;
  private final String url;
  private final Map<String, Function<Recipient, ShopEmail>> samples = new LinkedHashMap<>();

  Previews(EmailProperties settings, @Value("${cymbal-vault.public-url}") String publicUrl) {
    this.url = publicUrl.strip().replaceAll("/+$", "");
    this.templates = new Templates(url, !settings.replyAddress().isEmpty());
    String reset = url + "/cuenta/olvide-mi-contrasena";
    samples.put(
        "welcome", to -> new ShopEmail.Welcome(to, url + "/cuenta/confirmar?token=ejemplo"));
    samples.put("welcome-google", to -> new ShopEmail.Welcome(to, ""));
    samples.put(
        "confirm-address",
        to -> new ShopEmail.ConfirmAddress(to, url + "/cuenta/confirmar?token=ejemplo"));
    samples.put(
        "reset-password",
        to -> new ShopEmail.ResetPassword(to, url + "/cuenta/nueva-contrasena?token=ejemplo"));
    samples.put("password-changed", to -> new ShopEmail.PasswordChanged(to, reset));
    samples.put("admin-granted", to -> new ShopEmail.AdminGranted(to, url + "/storage"));
    samples.put("account-deleted", ShopEmail.AccountDeleted::new);
    samples.put("order-placed", to -> new ShopEmail.OrderPlaced(to, order(), false));
    samples.put("order-placed-paid", to -> new ShopEmail.OrderPlaced(to, order(), true));
    samples.put("payment-received", to -> new ShopEmail.PaymentReceived(to, order()));
    samples.put(
        "order-shipped",
        to ->
            new ShopEmail.OrderShipped(
                to, order(), "Estafeta", "8055 1234 5678", "https://www.estafeta.com/"));
    samples.put(
        "order-cancelled",
        to ->
            new ShopEmail.OrderCancelled(
                to, order(), "El platillo se vendió en la tienda antes de tu pedido.", true));
    samples.put(
        "new-order",
        to ->
            new ShopEmail.NewOrder(
                to, order(), new Recipient("ana@example.com", "Ana Pérez", "es"), url + "/sales"));
    Recipient client = new Recipient("ana@example.com", "Ana Pérez", "es");
    samples.put(
        "offer-received",
        to -> new ShopEmail.OfferReceived(to, bargain(null, null, "¿Lo dejas en 2,800?"), client));
    samples.put(
        "offer-accepted",
        to -> new ShopEmail.OfferAccepted(to, bargain(null, new BigDecimal("2800.00"), "")));
    samples.put(
        "offer-declined",
        to ->
            new ShopEmail.OfferDeclined(
                to, bargain(null, null, "Este precio ya es el más bajo que podemos dar.")));
    samples.put(
        "offer-countered",
        to ->
            new ShopEmail.OfferCountered(
                to, bargain(new BigDecimal("2900.00"), null, "Te lo dejo en 2,900 con envío.")));
    samples.put(
        "counter-taken",
        to ->
            new ShopEmail.CounterTaken(
                to, bargain(new BigDecimal("2900.00"), new BigDecimal("2900.00"), ""), client));
  }

  public List<String> names() {
    return List.copyOf(samples.keySet());
  }

  public Rendered render(String name, String language) {
    Function<Recipient, ShopEmail> sample = samples.get(name);
    if (sample == null) {
      throw new NotFoundException("email_unknown", "There is no email with this name");
    }
    String chosen = "en".equals(language) ? "en" : "es";
    return templates.render(sample.apply(new Recipient("ana@example.com", "Ana", chosen)));
  }

  private ShopEmail.Bargain bargain(BigDecimal counter, BigDecimal agreed, String note) {
    return new ShopEmail.Bargain(
        "Zildjian A Custom Crash 18\"",
        new BigDecimal("3000.00"),
        new BigDecimal("2800.00"),
        counter,
        agreed,
        "MXN",
        LocalDate.of(2027, 1, 7),
        note,
        url + "/catalogo/ofertas");
  }

  private Order order() {
    return new Order(
        "FT-1042",
        List.of(
            new Line("Zildjian K Custom Dark Ride 20\"", new BigDecimal("6800.00"), ""),
            new Line("Sabian HHX Evolution Crash 17\"", new BigDecimal("4950.00"), "")),
        new BigDecimal("250.00"),
        new BigDecimal("1620.69"),
        new BigDecimal("12000.00"),
        "MXN",
        List.of("Ana Pérez", "Av. Ejemplo 123, Col. Centro", "06000 Ciudad de México, CDMX"),
        url + "/cuenta");
  }
}
