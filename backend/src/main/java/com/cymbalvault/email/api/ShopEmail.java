package com.cymbalvault.email.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** One email of the shop, with everything that goes into it. */
public sealed interface ShopEmail {

  /** Each kind has its own sender. */
  enum Kind {
    ACCOUNT,
    ORDER
  }

  Recipient to();

  Kind kind();

  /**
   * @param language {@code es} or {@code en}; anything else is Spanish
   */
  record Recipient(String address, String name, String language) {

    public boolean english() {
      return "en".equals(language);
    }
  }

  // Accounts

  /**
   * After signing up.
   *
   * @param confirmLink for a password account, empty for one that came with Google
   */
  record Welcome(Recipient to, String confirmLink) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ACCOUNT;
    }
  }

  /** A new link to confirm the address, asked for on the account page. */
  record ConfirmAddress(Recipient to, String link) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ACCOUNT;
    }
  }

  /** The link that sets a new password, asked for on the sign-in page. */
  record ResetPassword(Recipient to, String link) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ACCOUNT;
    }
  }

  /** The password was changed or set, so that a stranger who did it is noticed. */
  record PasswordChanged(Recipient to, String resetLink) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ACCOUNT;
    }
  }

  /** The owner made the account an admin. */
  record AdminGranted(Recipient to, String link) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ACCOUNT;
    }
  }

  /** The account is gone, with everything in it. */
  record AccountDeleted(Recipient to) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ACCOUNT;
    }
  }

  // Orders. The module orders sends them.

  /**
   * One cymbal or other item of an order.
   *
   * @param picture an https address of a small picture, or empty
   */
  record Line(String name, BigDecimal price, String picture) {}

  /**
   * What an order email shows of the order.
   *
   * @param currency the ISO code, such as MXN
   * @param shipping empty while it is not known
   * @param tax how much of the total is tax, empty when it wasn't calculated
   * @param shipTo the lines of the address, empty for a pickup
   * @param link the page of the order, or empty
   */
  record Order(
      String number,
      List<Line> lines,
      BigDecimal shipping,
      BigDecimal tax,
      BigDecimal total,
      String currency,
      List<String> shipTo,
      String link) {

    public Order {
      lines = List.copyOf(lines);
      shipTo = shipTo == null ? List.of() : List.copyOf(shipTo);
    }
  }

  /**
   * The order is in.
   *
   * @param paid whether the payment arrived with it; otherwise the email says that it is awaited
   */
  record OrderPlaced(Recipient to, Order order, boolean paid) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /** The payment of an order arrived later, such as a bank transfer. */
  record PaymentReceived(Recipient to, Order order) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /**
   * The order left.
   *
   * @param carrier such as Estafeta, or empty
   * @param tracking the tracking number, or empty
   * @param trackingLink the carrier's page for it, or empty
   */
  record OrderShipped(
      Recipient to, Order order, String carrier, String tracking, String trackingLink)
      implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /**
   * The order won't be sent.
   *
   * @param reason in the shop's words, or empty
   * @param refunded whether money that was paid goes back
   */
  record OrderCancelled(Recipient to, Order order, String reason, boolean refunded)
      implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /**
   * To the shop itself: somebody ordered.
   *
   * @param customer who ordered, with their address
   */
  record NewOrder(Recipient to, Order order, Recipient customer, String adminLink)
      implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  // Offers on the price of a cymbal. They come from the sender of the orders.

  /**
   * What an email about an offer shows of it.
   *
   * @param cymbal its name, such as {@code Zildjian K Custom Dark Ride 20"}
   * @param asked what the shop asks
   * @param offered what the client offers
   * @param counter the shop's own price, or null
   * @param agreed the price both agree on, or null
   * @param currency the ISO code, such as MXN
   * @param until the last day of the answer that is awaited, or of the agreed price
   * @param note what the client or the shop wrote along, or empty
   * @param link the page where it is answered or seen
   */
  record Bargain(
      String cymbal,
      BigDecimal asked,
      BigDecimal offered,
      BigDecimal counter,
      BigDecimal agreed,
      String currency,
      LocalDate until,
      String note,
      String link) {}

  /** To the shop: a client made an offer. */
  record OfferReceived(Recipient to, Bargain offer, Recipient client) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /** To the client: the shop took their price. */
  record OfferAccepted(Recipient to, Bargain offer) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /** To the client: the shop said no. */
  record OfferDeclined(Recipient to, Bargain offer) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /** To the client: the shop answered with a price of its own. */
  record OfferCountered(Recipient to, Bargain offer) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }

  /** To the shop: the client took the shop's price. */
  record CounterTaken(Recipient to, Bargain offer, Recipient client) implements ShopEmail {
    @Override
    public Kind kind() {
      return Kind.ORDER;
    }
  }
}
