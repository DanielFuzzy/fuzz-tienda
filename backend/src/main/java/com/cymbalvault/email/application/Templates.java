package com.cymbalvault.email.application;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmail.AccountDeleted;
import com.cymbalvault.email.api.ShopEmail.AdminGranted;
import com.cymbalvault.email.api.ShopEmail.Bargain;
import com.cymbalvault.email.api.ShopEmail.ConfirmAddress;
import com.cymbalvault.email.api.ShopEmail.CounterTaken;
import com.cymbalvault.email.api.ShopEmail.NewOrder;
import com.cymbalvault.email.api.ShopEmail.OfferAccepted;
import com.cymbalvault.email.api.ShopEmail.OfferCountered;
import com.cymbalvault.email.api.ShopEmail.OfferDeclined;
import com.cymbalvault.email.api.ShopEmail.OfferReceived;
import com.cymbalvault.email.api.ShopEmail.Order;
import com.cymbalvault.email.api.ShopEmail.OrderCancelled;
import com.cymbalvault.email.api.ShopEmail.OrderPlaced;
import com.cymbalvault.email.api.ShopEmail.OrderShipped;
import com.cymbalvault.email.api.ShopEmail.PasswordChanged;
import com.cymbalvault.email.api.ShopEmail.PaymentReceived;
import com.cymbalvault.email.api.ShopEmail.Recipient;
import com.cymbalvault.email.api.ShopEmail.ResetPassword;
import com.cymbalvault.email.api.ShopEmail.Welcome;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

/**
 * Writes every email of the shop, in Spanish or in English, as HTML that mail programs show alike
 * and as plain text. The colors are those of the shop, on a light ground, because most mail
 * programs show emails light.
 */
public final class Templates {

  static final String SHOP = "Fuzz Tienda";

  private static final String FONT =
      "-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif";
  private static final String INK = "#141a23";
  private static final String MUTED = "#5b6576";
  private static final String VIOLET = "#6847d9";
  private static final String LINE = "#e3e6ee";
  private static final String GROUND = "#f3f5f9";
  private static final String PLATE = "#e6e0f7";

  /** The sign goes in front of these, the code always after. */
  private static final Set<String> DOLLARS = Set.of("MXN", "USD", "CAD");

  private final String publicUrl;
  private final boolean replies;

  /**
   * @param publicUrl the address of the shop, for links and the logo
   * @param replies whether an answer to an email reaches somebody
   */
  public Templates(String publicUrl, boolean replies) {
    this.publicUrl = publicUrl.strip().replaceAll("/+$", "");
    this.replies = replies;
  }

  public Rendered render(ShopEmail email) {
    return switch (email) {
      case Welcome welcome -> welcome(welcome);
      case ConfirmAddress confirm -> confirm(confirm);
      case ResetPassword reset -> reset(reset);
      case PasswordChanged changed -> passwordChanged(changed);
      case AdminGranted granted -> adminGranted(granted);
      case AccountDeleted deleted -> accountDeleted(deleted);
      case OrderPlaced placed -> orderPlaced(placed);
      case PaymentReceived paid -> paymentReceived(paid);
      case OrderShipped shipped -> orderShipped(shipped);
      case OrderCancelled cancelled -> orderCancelled(cancelled);
      case NewOrder order -> newOrder(order);
      case OfferReceived received -> offerReceived(received);
      case OfferAccepted accepted -> offerAccepted(accepted);
      case OfferDeclined declined -> offerDeclined(declined);
      case OfferCountered countered -> offerCountered(countered);
      case CounterTaken taken -> counterTaken(taken);
    };
  }

  private Rendered welcome(Welcome email) {
    Page page = new Page(email.to(), false);
    boolean confirm = present(email.confirmLink());
    page.greeting()
        .paragraph(
            page.say(
                "Gracias por crear tu cuenta en Fuzz Tienda. Con ella, tus platillos favoritos y tu"
                    + " carrito te siguen en cualquier dispositivo.",
                "Thank you for creating your account at Fuzz Tienda. With it, your favorite cymbals"
                    + " and your cart stay with you on any device."));
    if (confirm) {
      page.paragraph(
              page.say(
                  "Confirma tu correo con este botón. El enlace vale por dos días.",
                  "Please confirm your email with this button. The link works for two days."))
          .button(page.say("Confirmar mi correo", "Confirm my email"), email.confirmLink())
          .small(
              page.say(
                  "Si no creaste esta cuenta, ignora este correo y no pasará nada.",
                  "If you didn't create this account, ignore this email and nothing happens."));
    } else {
      page.button(page.say("Ver los platillos", "See the cymbals"), publicUrl + "/catalogo");
    }
    return page.done(
        page.say("Te damos la bienvenida a Fuzz Tienda", "Welcome to Fuzz Tienda"),
        confirm
            ? page.say("Confirma tu correo para terminar.", "Confirm your email to finish.")
            : page.say("Tu cuenta está lista.", "Your account is ready."));
  }

  private Rendered confirm(ConfirmAddress email) {
    Page page = new Page(email.to(), false);
    page.greeting()
        .paragraph(
            page.say(
                "Para confirmar tu correo, usa este botón. El enlace vale por dos días.",
                "To confirm your email, use this button. The link works for two days."))
        .button(page.say("Confirmar mi correo", "Confirm my email"), email.link())
        .small(
            page.say(
                "Si no lo pediste, ignora este correo.",
                "If you didn't ask for it, ignore this email."));
    return page.done(
        page.say("Confirma tu correo en Fuzz Tienda", "Confirm your email at Fuzz Tienda"),
        page.say("Un clic y listo.", "One click and you're done."));
  }

  private Rendered reset(ResetPassword email) {
    Page page = new Page(email.to(), false);
    page.greeting()
        .paragraph(
            page.say(
                "Alguien pidió una contraseña nueva para tu cuenta de Fuzz Tienda. Si fuiste tú,"
                    + " elígela con este botón. El enlace vale por una hora y funciona una sola"
                    + " vez.",
                "Somebody asked for a new password for your Fuzz Tienda account. If it was you,"
                    + " choose it with this button. The link works for one hour, and only once."))
        .button(page.say("Elegir una contraseña nueva", "Choose a new password"), email.link())
        .small(
            page.say(
                "Si no lo pediste, ignora este correo: tu contraseña sigue igual.",
                "If you didn't ask for it, ignore this email: your password stays as it is."));
    return page.done(
        page.say("Restablece tu contraseña de Fuzz Tienda", "Reset your Fuzz Tienda password"),
        page.say("El enlace vale por una hora.", "The link works for one hour."));
  }

  private Rendered passwordChanged(PasswordChanged email) {
    Page page = new Page(email.to(), false);
    page.greeting()
        .paragraph(
            page.say(
                "La contraseña de tu cuenta de Fuzz Tienda acaba de cambiar, y se cerraron las"
                    + " sesiones abiertas en otros dispositivos.",
                "The password of your Fuzz Tienda account was just changed, and the sessions on"
                    + " other devices were signed out."))
        .paragraph(
            page.say(
                "Si fuiste tú, no tienes que hacer nada. Si no, elige otra contraseña ahora mismo.",
                "If it was you, there is nothing to do. If not, choose another password right"
                    + " away."))
        .button(page.say("Elegir otra contraseña", "Choose another password"), email.resetLink());
    return page.done(
        page.say("Tu contraseña de Fuzz Tienda cambió", "Your Fuzz Tienda password was changed"),
        page.say("Si no fuiste tú, cámbiala ahora.", "If it wasn't you, change it now."));
  }

  private Rendered adminGranted(AdminGranted email) {
    Page page = new Page(email.to(), false);
    page.greeting()
        .paragraph(
            page.say(
                "El dueño de Fuzz Tienda te dio acceso de administración. Ahora ves y cambias toda"
                    + " la colección: los platillos, sus precios, el almacén y las ventas.",
                "The owner of Fuzz Tienda gave you admin access. You now see and change the whole"
                    + " collection: the cymbals, their prices, the storage and the sales."))
        .button(page.say("Abrir la aplicación", "Open the application"), email.link())
        .small(
            page.say(
                "Si crees que es un error, avísale al dueño.",
                "If you think this is a mistake, let the owner know."));
    return page.done(
        page.say("Ya puedes administrar Fuzz Tienda", "You can now manage Fuzz Tienda"),
        page.say("Tienes acceso de administración.", "You have admin access."));
  }

  private Rendered accountDeleted(AccountDeleted email) {
    Page page = new Page(email.to(), false);
    page.greeting()
        .paragraph(
            page.say(
                "Borramos tu cuenta de Fuzz Tienda y todo lo que guardabas en ella, como tus"
                    + " favoritos y tu carrito.",
                "We deleted your Fuzz Tienda account and everything in it, such as your favorites"
                    + " and your cart."))
        .paragraph(
            page.say(
                "Gracias por haber pasado por aquí. Si quieres volver, puedes crear una cuenta"
                    + " nueva cuando quieras.",
                "Thank you for stopping by. If you want to come back, you can create a new account"
                    + " whenever you like."))
        .button(page.say("Ver los platillos", "See the cymbals"), publicUrl + "/catalogo");
    return page.done(
        page.say("Tu cuenta de Fuzz Tienda se borró", "Your Fuzz Tienda account was deleted"),
        page.say("Gracias por haber pasado por aquí.", "Thank you for stopping by."));
  }

  private Rendered orderPlaced(OrderPlaced email) {
    Order order = email.order();
    Page page = new Page(email.to(), true);
    page.greeting()
        .paragraph(
            page.say(
                "Gracias por tu compra. Este es tu pedido " + order.number() + ".",
                "Thank you for your purchase. This is your order " + order.number() + "."))
        .paragraph(
            email.paid()
                ? page.say(
                    "Ya recibimos tu pago. Te avisaremos cuando tu pedido salga.",
                    "We have your payment. We'll let you know when your order leaves.")
                : page.say(
                    "Apartamos tus platillos mientras llega el pago. Te escribimos en cuanto lo"
                        + " recibamos.",
                    "We are holding your cymbals while the payment arrives. We'll write as soon as"
                        + " we receive it."))
        .order(order)
        .orderButton(order);
    return page.done(
        page.say(
            "Recibimos tu pedido " + order.number(), "We received your order " + order.number()),
        page.say("Total: ", "Total: ") + money(order.total(), order.currency(), page.english));
  }

  private Rendered paymentReceived(PaymentReceived email) {
    Order order = email.order();
    Page page = new Page(email.to(), true);
    page.greeting()
        .paragraph(
            page.say(
                "Gracias, llegó tu pago. Ahora preparamos tu pedido y te avisaremos cuando salga.",
                "Thank you, your payment arrived. We are now getting your order ready and will let"
                    + " you know when it leaves."))
        .order(order)
        .orderButton(order);
    return page.done(
        page.say(
            "Recibimos el pago de tu pedido " + order.number(),
            "We received the payment for order " + order.number()),
        page.say("Ahora preparamos tu pedido.", "We are getting your order ready."));
  }

  private Rendered orderShipped(OrderShipped email) {
    Order order = email.order();
    Page page = new Page(email.to(), true);
    String carrier = present(email.carrier()) ? email.carrier().strip() : null;
    page.greeting()
        .paragraph(
            carrier == null
                ? page.say("Tu pedido ya salió.", "Your order has left.")
                : page.say(
                    "Tu pedido ya salió con " + carrier + ".",
                    "Your order has left with " + carrier + "."));
    if (present(email.tracking())) {
      page.paragraph(page.say("Número de guía: ", "Tracking number: ") + email.tracking().strip());
    }
    if (present(email.trackingLink())) {
      page.button(page.say("Seguir mi envío", "Track my parcel"), email.trackingLink());
    }
    page.order(order);
    return page.done(
        page.say(
            "Tu pedido " + order.number() + " va en camino",
            "Your order " + order.number() + " is on its way"),
        carrier == null
            ? page.say("Ya salió.", "It has left.")
            : page.say("Va con " + carrier + ".", "It travels with " + carrier + "."));
  }

  private Rendered orderCancelled(OrderCancelled email) {
    Order order = email.order();
    Page page = new Page(email.to(), true);
    page.greeting()
        .paragraph(
            page.say(
                "Cancelamos tu pedido " + order.number() + ".",
                "We cancelled your order " + order.number() + "."));
    if (present(email.reason())) {
      page.paragraph(page.say("Motivo: ", "Reason: ") + email.reason().strip());
    }
    if (email.refunded()) {
      page.paragraph(
          page.say(
              "Te devolvemos lo que pagaste por el mismo medio. Según tu banco, puede tardar unos"
                  + " días en verse.",
              "We are returning what you paid the same way you paid. Depending on your bank, it"
                  + " can take a few days to show."));
    }
    page.order(order);
    return page.done(
        page.say(
            "Tu pedido " + order.number() + " se canceló",
            "Your order " + order.number() + " was cancelled"),
        email.refunded()
            ? page.say("Te devolvemos lo que pagaste.", "We are returning what you paid.")
            : page.say("Lo sentimos.", "We are sorry."));
  }

  private Rendered newOrder(NewOrder email) {
    Order order = email.order();
    Recipient customer = email.customer();
    String who =
        present(customer.name())
            ? customer.name().strip() + " (" + customer.address() + ")"
            : customer.address();
    Page page = new Page(email.to(), true);
    String total = money(order.total(), order.currency(), page.english);
    page.paragraph(
            page.say(
                who + " hizo el pedido " + order.number() + ".",
                who + " placed the order " + order.number() + "."))
        .order(order);
    if (present(email.adminLink())) {
      page.button(page.say("Abrir el pedido", "Open the order"), email.adminLink());
    }
    return page.done(
        page.say(
            "Nuevo pedido " + order.number() + " por " + total,
            "New order " + order.number() + " for " + total),
        who);
  }

  private Rendered offerReceived(OfferReceived email) {
    Bargain offer = email.offer();
    Page page = new Page(email.to(), Topic.OFFER);
    String who = who(email.client());
    String offered = money(offer.offered(), offer.currency(), page.english);
    String asked = money(offer.asked(), offer.currency(), page.english);
    String cymbal = offer.cymbal();
    page.paragraph(
        page.say(
            who + " ofrece " + offered + " por " + cymbal + ", que está en " + asked + ".",
            who + " offers " + offered + " for " + cymbal + ", which is at " + asked + "."));
    page.quote(page.say("Su mensaje", "Their message"), offer.note());
    page.paragraph(
            page.say(
                "Puedes aceptarla, rechazarla o proponer otro precio hasta el "
                    + date(offer.until(), page.english)
                    + ". Después se vence sola.",
                "You can accept it, decline it or propose another price until "
                    + date(offer.until(), page.english)
                    + ". After that it expires by itself."))
        .button(page.say("Contestar la oferta", "Answer the offer"), offer.link());
    return page.done(
        page.say(
            "Nueva oferta de " + offered + " por " + offer.cymbal(),
            "New offer of " + offered + " for " + offer.cymbal()),
        who);
  }

  private Rendered offerAccepted(OfferAccepted email) {
    Bargain offer = email.offer();
    Page page = new Page(email.to(), Topic.OFFER);
    String agreed = money(offer.agreed(), offer.currency(), page.english);
    page.greeting()
        .paragraph(
            page.say(
                "Buenas noticias: aceptamos " + agreed + " por " + offer.cymbal() + ".",
                "Good news: we accept " + agreed + " for " + offer.cymbal() + "."))
        .quote(page.say("Mensaje de la tienda", "Message from the shop"), offer.note())
        .paragraph(
            page.say(
                "Te guardamos ese precio hasta el "
                    + date(offer.until(), page.english)
                    + ". Escríbenos para acordar el pago y la entrega.",
                "We keep that price for you until "
                    + date(offer.until(), page.english)
                    + ". Write to us to arrange the payment and the delivery."))
        .button(page.say("Ver mis ofertas", "See my offers"), offer.link());
    return page.done(
        page.say(
            "Aceptamos tu oferta por " + offer.cymbal(),
            "We accepted your offer for " + offer.cymbal()),
        page.say("Precio acordado: ", "Agreed price: ") + agreed);
  }

  private Rendered offerDeclined(OfferDeclined email) {
    Bargain offer = email.offer();
    Page page = new Page(email.to(), Topic.OFFER);
    String offered = money(offer.offered(), offer.currency(), page.english);
    page.greeting()
        .paragraph(
            page.say(
                "Gracias por tu oferta de "
                    + offered
                    + " por "
                    + offer.cymbal()
                    + ". Esta vez no podemos aceptarla.",
                "Thank you for your offer of "
                    + offered
                    + " for "
                    + offer.cymbal()
                    + ". This time we can't accept it."))
        .quote(page.say("Mensaje de la tienda", "Message from the shop"), offer.note())
        .button(page.say("Ver mis ofertas", "See my offers"), offer.link());
    return page.done(
        page.say(
            "Tu oferta por " + offer.cymbal() + " no fue aceptada",
            "Your offer for " + offer.cymbal() + " was not accepted"),
        page.say("Gracias por ofertar.", "Thank you for your offer."));
  }

  private Rendered offerCountered(OfferCountered email) {
    Bargain offer = email.offer();
    Page page = new Page(email.to(), Topic.OFFER);
    String offered = money(offer.offered(), offer.currency(), page.english);
    String counter = money(offer.counter(), offer.currency(), page.english);
    page.greeting()
        .paragraph(
            page.say(
                "Gracias por tu oferta de "
                    + offered
                    + " por "
                    + offer.cymbal()
                    + ". Te proponemos "
                    + counter
                    + ".",
                "Thank you for your offer of "
                    + offered
                    + " for "
                    + offer.cymbal()
                    + ". We propose "
                    + counter
                    + "."))
        .quote(page.say("Mensaje de la tienda", "Message from the shop"), offer.note())
        .paragraph(
            page.say(
                "Puedes aceptar ese precio o rechazarlo hasta el "
                    + date(offer.until(), page.english)
                    + ".",
                "You can accept that price or turn it down until "
                    + date(offer.until(), page.english)
                    + "."))
        .button(page.say("Contestar", "Answer"), offer.link());
    return page.done(
        page.say(
            "Te proponemos " + counter + " por " + offer.cymbal(),
            "We propose " + counter + " for " + offer.cymbal()),
        page.say("Tu oferta fue de ", "You offered ") + offered);
  }

  private Rendered counterTaken(CounterTaken email) {
    Bargain offer = email.offer();
    Page page = new Page(email.to(), Topic.OFFER);
    String who = who(email.client());
    String agreed = money(offer.agreed(), offer.currency(), page.english);
    page.paragraph(
            page.say(
                who + " aceptó tu precio de " + agreed + " por " + offer.cymbal() + ".",
                who + " accepted your price of " + agreed + " for " + offer.cymbal() + "."))
        .paragraph(
            page.say(
                "El precio vale hasta el "
                    + date(offer.until(), page.english)
                    + ". Ponte en contacto para el pago y la entrega.",
                "The price holds until "
                    + date(offer.until(), page.english)
                    + ". Get in touch for the payment and the delivery."))
        .button(page.say("Ver la oferta", "See the offer"), offer.link());
    return page.done(
        page.say(
            "Precio acordado: " + agreed + " por " + offer.cymbal(),
            "Agreed price: " + agreed + " for " + offer.cymbal()),
        who);
  }

  /** Their name with the address, or only the address. */
  private static String who(Recipient person) {
    return present(person.name())
        ? person.name().strip() + " (" + person.address() + ")"
        : person.address();
  }

  /** {@code 3 de enero de 2027}, or {@code January 3, 2027}. */
  static String date(LocalDate day, boolean english) {
    DateTimeFormatter format =
        english
            ? DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
            : DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.of("es", "MX"));
    return day.format(format);
  }

  /** {@code $1,234.50 MXN}, or {@code 1,234.50 EUR} for currencies without a dollar sign. */
  static String money(BigDecimal amount, String currency, boolean english) {
    Locale locale = english ? Locale.US : Locale.of("es", "MX");
    DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(locale));
    String number = format.format(amount.setScale(2, RoundingMode.HALF_UP));
    String code = currency == null ? "" : currency.strip().toUpperCase(Locale.ROOT);
    return (DOLLARS.contains(code) ? "$" : "") + number + (code.isEmpty() ? "" : " " + code);
  }

  static String escape(String text) {
    StringBuilder escaped = new StringBuilder(text.length());
    for (char each : text.toCharArray()) {
      switch (each) {
        case '&' -> escaped.append("&amp;");
        case '<' -> escaped.append("&lt;");
        case '>' -> escaped.append("&gt;");
        case '"' -> escaped.append("&quot;");
        case '\'' -> escaped.append("&#39;");
        default -> escaped.append(each);
      }
    }
    return escaped.toString();
  }

  /** Only web addresses go into links, so that no other kind of link can be slipped in. */
  static String safeLink(String link) {
    String address = link == null ? "" : link.strip();
    try {
      String scheme = URI.create(address).getScheme();
      if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) {
        return address;
      }
    } catch (IllegalArgumentException _) {
      // Not an address at all.
    }
    throw new IllegalArgumentException("Not a web address");
  }

  private static boolean present(String text) {
    return text != null && !text.isBlank();
  }

  /** What the email is about, for the line that says why it came. */
  private enum Topic {
    ACCOUNT,
    ORDER,
    OFFER
  }

  /** One email being written, as HTML and as text side by side. */
  private final class Page {

    private final Recipient to;
    private final boolean english;
    private final Topic topic;
    private final StringBuilder html = new StringBuilder();
    private final StringBuilder text = new StringBuilder();

    Page(Recipient to, boolean aboutAnOrder) {
      this(to, aboutAnOrder ? Topic.ORDER : Topic.ACCOUNT);
    }

    Page(Recipient to, Topic topic) {
      this.to = to;
      this.english = to.english();
      this.topic = topic;
    }

    String say(String spanish, String inEnglish) {
      return english ? inEnglish : spanish;
    }

    Page greeting() {
      String name = present(to.name()) ? to.name().strip() : null;
      String line =
          name == null ? say("Hola:", "Hello,") : say("Hola, " + name + ":", "Hi " + name + ",");
      return paragraph(line);
    }

    Page paragraph(String words) {
      html.append("<p style=\"margin:0 0 16px;\">").append(escape(words)).append("</p>");
      text.append(words).append("\n\n");
      return this;
    }

    Page small(String words) {
      html.append("<p style=\"margin:16px 0 0;font-size:13px;color:")
          .append(MUTED)
          .append(";\">")
          .append(escape(words))
          .append("</p>");
      text.append(words).append("\n\n");
      return this;
    }

    /** What somebody wrote, set apart, or nothing when they wrote nothing. */
    Page quote(String label, String words) {
      if (!present(words)) {
        return this;
      }
      html.append("<p style=\"margin:0 0 16px;padding:10px 14px;border-left:3px solid ")
          .append(VIOLET)
          .append(";background:")
          .append(GROUND)
          .append(";\"><span style=\"font-size:13px;color:")
          .append(MUTED)
          .append(";\">")
          .append(escape(label))
          .append("</span><br>")
          .append(escape(words.strip()))
          .append("</p>");
      text.append(label).append(": \u201c").append(words.strip()).append("\u201d\n\n");
      return this;
    }

    Page button(String label, String link) {
      String address = escape(safeLink(link));
      html.append(
              "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\""
                  + " style=\"margin:8px 0 20px;\"><tr><td style=\"background:")
          .append(VIOLET)
          .append(";border-radius:8px;\"><a href=\"")
          .append(address)
          .append(
              "\" style=\"display:inline-block;padding:12px 22px;font-weight:600;color:#ffffff;"
                  + "text-decoration:none;border-radius:8px;\">")
          .append(escape(label))
          .append("</a></td></tr></table>")
          .append("<p style=\"margin:0 0 16px;font-size:13px;color:")
          .append(MUTED)
          .append(";\">")
          .append(
              escape(
                  say(
                      "Si el botón no funciona, copia esta dirección en tu navegador:",
                      "If the button doesn't work, copy this address into your browser:")))
          .append("<br><a href=\"")
          .append(address)
          .append("\" style=\"color:")
          .append(VIOLET)
          .append(";word-break:break-all;\">")
          .append(address)
          .append("</a></p>");
      text.append(label).append(":\n").append(safeLink(link)).append("\n\n");
      return this;
    }

    Page orderButton(Order order) {
      return present(order.link())
          ? button(say("Ver mi pedido", "See my order"), order.link())
          : this;
    }

    Page order(Order order) {
      html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"")
          .append(" border=\"0\" style=\"margin:8px 0 20px;border-collapse:collapse;\">")
          .append("<tr><td colspan=\"2\" style=\"padding:0 0 8px;font-size:13px;color:")
          .append(MUTED)
          .append(";\">")
          .append(escape(say("Pedido ", "Order ") + order.number()))
          .append("</td></tr>");
      text.append(say("Pedido ", "Order ")).append(order.number()).append("\n");
      for (ShopEmail.Line line : order.lines()) {
        html.append("<tr><td style=\"padding:10px 0;border-top:1px solid ")
            .append(LINE)
            .append(";\">");
        if (present(line.picture())) {
          html.append("<img src=\"")
              .append(escape(safeLink(line.picture())))
              .append("\" alt=\"\" width=\"48\" height=\"48\" style=\"vertical-align:middle;")
              .append("border-radius:6px;margin-right:10px;object-fit:cover;\">");
        }
        html.append(escape(line.name()))
            .append("</td><td align=\"right\" style=\"padding:10px 0 10px 12px;white-space:nowrap;")
            .append("border-top:1px solid ")
            .append(LINE)
            .append(";\">")
            .append(escape(money(line.price(), order.currency(), english)))
            .append("</td></tr>");
        text.append("- ")
            .append(line.name())
            .append(": ")
            .append(money(line.price(), order.currency(), english))
            .append("\n");
      }
      String shipping =
          order.shipping() == null
              ? say("por confirmar", "to be confirmed")
              : order.shipping().signum() == 0
                  ? say("gratis", "free")
                  : money(order.shipping(), order.currency(), english);
      row(say("Envío", "Shipping"), shipping, false);
      row(say("Total", "Total"), money(order.total(), order.currency(), english), true);
      if (order.tax() != null && order.tax().signum() > 0) {
        row(
            say("IVA incluido en el total", "VAT (IVA) included in the total"),
            money(order.tax(), order.currency(), english),
            false);
      }
      html.append("</table>");
      if (!order.shipTo().isEmpty()) {
        html.append("<p style=\"margin:0 0 16px;\"><strong>")
            .append(escape(say("Se envía a", "Ships to")))
            .append("</strong><br>")
            .append(String.join("<br>", order.shipTo().stream().map(Templates::escape).toList()))
            .append("</p>");
        text.append("\n")
            .append(say("Se envía a", "Ships to"))
            .append(":\n")
            .append(String.join("\n", order.shipTo()))
            .append("\n");
      }
      text.append("\n");
      return this;
    }

    private void row(String label, String value, boolean strong) {
      String weight = strong ? "font-weight:700;" : "";
      html.append("<tr><td style=\"padding:10px 0;border-top:1px solid ")
          .append(LINE)
          .append(";")
          .append(weight)
          .append("\">")
          .append(escape(label))
          .append("</td><td align=\"right\" style=\"padding:10px 0 10px 12px;white-space:nowrap;")
          .append("border-top:1px solid ")
          .append(LINE)
          .append(";")
          .append(weight)
          .append("\">")
          .append(escape(value))
          .append("</td></tr>");
      text.append(label).append(": ").append(value).append("\n");
    }

    Rendered done(String subject, String preheader) {
      String why =
          switch (topic) {
            case ORDER ->
                say(
                    "Recibes este correo por un pedido en Fuzz Tienda.",
                    "You get this email because of an order at Fuzz Tienda.");
            case OFFER ->
                say(
                    "Recibes este correo por una oferta en Fuzz Tienda.",
                    "You get this email because of an offer at Fuzz Tienda.");
            case ACCOUNT ->
                say(
                    "Recibes este correo por tu cuenta en Fuzz Tienda.",
                    "You get this email because of your account at Fuzz Tienda.");
          };
      String answer =
          replies
              ? say(
                  " ¿Tienes una pregunta? Contesta este correo.",
                  " A question? Just reply to this email.")
              : "";
      String host = URI.create(publicUrl).getHost();
      String document =
          """
          <!DOCTYPE html>
          <html lang="%1$s"><head><meta charset="utf-8">\
          <meta name="viewport" content="width=device-width,initial-scale=1">\
          <meta name="color-scheme" content="light"><title>%2$s</title></head>\
          <body style="margin:0;padding:0;background:%3$s;">\
          <div style="display:none;max-height:0;overflow:hidden;opacity:0;">%4$s</div>\
          <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" \
          style="background:%3$s;"><tr><td align="center" style="padding:24px 12px;">\
          <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" \
          style="max-width:560px;">\
          <tr><td align="center" style="padding:0 0 16px;"><a href="%5$s/catalogo">\
          <img src="%5$s/fuzz-tienda.png" alt="%6$s" width="196" height="40" \
          style="display:block;border:0;padding:8px 14px;background:%7$s;border-radius:10px;">\
          </a></td></tr>\
          <tr><td style="background:#ffffff;border-radius:12px;border-top:4px solid %8$s;\
          padding:28px 28px 20px;font-family:%9$s;font-size:16px;line-height:1.5;color:%10$s;">\
          %11$s</td></tr>\
          <tr><td style="padding:16px 8px;font-family:%9$s;font-size:12px;line-height:1.5;\
          color:%12$s;text-align:center;">%13$s<br><a href="%5$s" style="color:%12$s;">%6$s · %14$s\
          </a></td></tr>\
          </table></td></tr></table></body></html>
          """
              .formatted(
                  english ? "en" : "es",
                  escape(subject),
                  GROUND,
                  escape(preheader),
                  escape(publicUrl),
                  SHOP,
                  PLATE,
                  VIOLET,
                  FONT,
                  INK,
                  html,
                  MUTED,
                  escape(why + answer),
                  escape(host == null ? publicUrl : host));
      String plain = text.toString().strip() + "\n\n-- \n" + why + answer + "\n" + publicUrl + "\n";
      return new Rendered(subject, document, plain);
    }
  }
}
