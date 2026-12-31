package com.cymbalvault.email.application;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmail.Line;
import com.cymbalvault.email.api.ShopEmail.Order;
import com.cymbalvault.email.api.ShopEmail.Recipient;
import com.cymbalvault.shared.domain.NotFoundException;
import java.math.BigDecimal;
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

  private Order order() {
    return new Order(
        "FT-1042",
        List.of(
            new Line("Zildjian K Custom Dark Ride 20\"", new BigDecimal("6800.00"), ""),
            new Line("Sabian HHX Evolution Crash 17\"", new BigDecimal("4950.00"), "")),
        new BigDecimal("250.00"),
        new BigDecimal("12000.00"),
        "MXN",
        List.of("Ana Pérez", "Av. Ejemplo 123, Col. Centro", "06000 Ciudad de México, CDMX"),
        url + "/cuenta");
  }
}
