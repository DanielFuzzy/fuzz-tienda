package com.cymbalvault.orders.application;

import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.CustomerOrder.Contact;
import com.cymbalvault.orders.domain.CustomerOrder.Delivery;
import com.cymbalvault.orders.domain.CustomerOrder.Returns;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Whoever collects the money, on a page of their own. Card details never come here. */
public interface PaymentGateway {

  enum Mode {
    /** Nothing is set, or something that can't work. */
    OFF,
    /** With test keys. No money moves, so only admins may try it. */
    TEST,
    /** There are live keys, but the owner hasn't approved selling with them. */
    LIVE_NOT_APPROVED,
    LIVE
  }

  Mode mode();

  /** Whether the payment page asks where the order goes. */
  boolean asksForAddress();

  /** Whether the gateway works out the tax that the prices include. */
  boolean calculatesTax();

  /** Asking again for the same order gives the same page. */
  Session open(CustomerOrder order);

  Session find(String sessionId);

  /**
   * What of a payment went back to the customer by now.
   *
   * @param now kept with the answer
   */
  Returns returnsOf(String paymentId, Instant now);

  /** Nobody can pay on the page any more, unless somebody just has. The answer tells. */
  Session close(String sessionId);

  /**
   * Reads what the gateway announces. Empty for announcements that don't matter here.
   *
   * @param body exactly as it arrived, because the signature covers every byte
   */
  Optional<Event> read(byte[] body, String signature) throws UntrustedEventException;

  /** Where the payment of a page stands. */
  enum Outcome {
    OPEN,
    PAID,
    /** Done, but the money is still on its way. */
    WAITING,
    FAILED,
    EXPIRED
  }

  /**
   * @param orderId the order it was made for, null when it isn't one of ours
   * @param url null once nobody can pay there any more
   * @param collected the total of the page
   * @param tax how much of it is tax, null when it wasn't calculated
   * @param paymentId null until there is a payment
   */
  record Session(
      String id,
      UUID orderId,
      String url,
      Outcome outcome,
      Money collected,
      BigDecimal tax,
      String paymentId,
      Contact contact,
      Delivery delivery) {}

  /**
   * @param session null when it is about money that goes back
   * @param paymentId the payment that money goes back from. What exactly has to be asked
   */
  record Event(String id, String type, Session session, String paymentId) {}

  final class UntrustedEventException extends Exception {}

  /** The gateway doesn't answer or refuses. The message is for the log and holds no secrets. */
  final class UnavailableException extends RuntimeException {
    public UnavailableException(String message) {
      super(message);
    }
  }
}
