package com.cymbalvault.orders.infrastructure;

import com.cymbalvault.orders.application.PaymentGateway;
import com.cymbalvault.orders.application.ShopPictures;
import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.CustomerOrder.Contact;
import com.cymbalvault.orders.domain.CustomerOrder.Delivery;
import com.cymbalvault.orders.domain.CustomerOrder.Dispute;
import com.cymbalvault.orders.domain.CustomerOrder.Returns;
import com.cymbalvault.orders.domain.OrderLine;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.stripe.StripeClient;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Address;
import com.stripe.model.Charge;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.StripeObject;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.DisputeListParams;
import com.stripe.param.RefundListParams;
import com.stripe.param.checkout.SessionCreateParams;
import com.stripe.param.checkout.SessionCreateParams.AdaptivePricing;
import com.stripe.param.checkout.SessionCreateParams.AutomaticTax;
import com.stripe.param.checkout.SessionCreateParams.CustomText;
import com.stripe.param.checkout.SessionCreateParams.LineItem;
import com.stripe.param.checkout.SessionCreateParams.LineItem.PriceData;
import com.stripe.param.checkout.SessionCreateParams.LineItem.PriceData.ProductData;
import com.stripe.param.checkout.SessionCreateParams.PaymentIntentData;
import com.stripe.param.checkout.SessionCreateParams.ShippingAddressCollection;
import com.stripe.param.checkout.SessionRetrieveParams;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Stripe's hosted Checkout. The only class that knows Stripe's library. */
@Component
class StripeGateway implements PaymentGateway {

  private static final String ORDER = "order_id";

  /** All of them count in hundredths with Stripe too. Others may have rules of their own. */
  private static final Set<String> CURRENCIES = Set.of("MXN", "USD", "EUR", "CAD", "GBP");

  private static final Map<String, Outcome> EVENTS =
      Map.of(
          "checkout.session.async_payment_succeeded", Outcome.PAID,
          "checkout.session.async_payment_failed", Outcome.FAILED,
          "checkout.session.expired", Outcome.EXPIRED);
  private static final String COMPLETED = "checkout.session.completed";

  /** They only say that something about the money changed. What it is now is asked for. */
  private static final Set<String> RETURNS =
      Set.of(
          "charge.refunded",
          "refund.updated",
          "refund.failed",
          "charge.dispute.created",
          "charge.dispute.updated",
          "charge.dispute.closed");

  /** Tells the payments of this checkout apart in Stripe's dashboard. */
  private static final String CHECKOUT = "fuzz_tienda_cart_qmzkwtbh";

  private final StripeProperties settings;
  private final Mode mode;
  private final String publicUrl;
  private final StripeClient stripe;

  StripeGateway(StripeProperties settings, @Value("${cymbal-vault.public-url}") String publicUrl) {
    this.settings = settings;
    this.mode = settings.mode();
    this.publicUrl = publicUrl.replaceAll("/+$", "");
    this.stripe =
        mode == Mode.OFF
            ? null
            : StripeClient.builder()
                .setApiKey(settings.secretKey().strip())
                .setApiBase(settings.url().toString())
                .setConnectTimeout(5_000)
                .setReadTimeout(20_000)
                .setMaxNetworkRetries(2)
                .build();
  }

  @Override
  public Mode mode() {
    return mode;
  }

  @Override
  public boolean asksForAddress() {
    return !settings.countries().isEmpty();
  }

  @Override
  public boolean calculatesTax() {
    return settings.tax();
  }

  /** The same key and the same content, so that Stripe answers with the same page. */
  @Override
  public Session open(CustomerOrder order) {
    SessionCreateParams params = page(order);
    RequestOptions once = RequestOptions.builder().setIdempotencyKey("order-" + order.id()).build();
    return call(() -> stripe.v1().checkout().sessions().create(params, once));
  }

  /** With the payment itself, because only that tells whether cash is awaited or didn't come. */
  @Override
  public Session find(String sessionId) {
    SessionRetrieveParams params =
        SessionRetrieveParams.builder().addExpand("payment_intent").build();
    return call(() -> stripe.v1().checkout().sessions().retrieve(sessionId, params));
  }

  @Override
  public Returns returnsOf(String paymentId, Instant now) {
    try {
      long refunded =
          stripe
              .v1()
              .refunds()
              .list(RefundListParams.builder().setPaymentIntent(paymentId).setLimit(100L).build())
              .getData()
              .stream()
              .filter(each -> "succeeded".equals(each.getStatus()))
              .mapToLong(Refund::getAmount)
              .sum();
      Set<Dispute> disputes =
          stripe
              .v1()
              .disputes()
              .list(DisputeListParams.builder().setPaymentIntent(paymentId).setLimit(100L).build())
              .getData()
              .stream()
              .map(each -> dispute(each.getStatus()))
              .collect(Collectors.toSet());
      Dispute worst =
          Stream.of(Dispute.OPEN, Dispute.LOST, Dispute.WON)
              .filter(disputes::contains)
              .findFirst()
              .orElse(null);
      return new Returns(BigDecimal.valueOf(refunded, 2), worst, now);
    } catch (StripeException exception) {
      throw unavailable(exception);
    }
  }

  private static Dispute dispute(String status) {
    return switch (status) {
      case "lost" -> Dispute.LOST;
      case "won", "warning_closed", "prevented" -> Dispute.WON;
      default -> Dispute.OPEN;
    };
  }

  @Override
  public Session close(String sessionId) {
    try {
      return session(stripe.v1().checkout().sessions().expire(sessionId));
    } catch (InvalidRequestException _) {
      // It was paid or ran out a moment ago.
      return find(sessionId);
    } catch (StripeException exception) {
      throw unavailable(exception);
    }
  }

  @Override
  public Optional<Event> read(byte[] body, String signature) throws UntrustedEventException {
    if (signature == null) {
      throw new UntrustedEventException();
    }
    String text = new String(body, StandardCharsets.UTF_8);
    String secret = settings.webhookSecret().strip();
    com.stripe.model.Event event;
    try {
      // First of all, so that nothing unsigned is even parsed.
      Webhook.Signature.verifyHeader(text, signature, secret, Webhook.DEFAULT_TOLERANCE);
      event = Webhook.constructEvent(text, signature, secret);
    } catch (SignatureVerificationException _) {
      throw new UntrustedEventException();
    }
    String type = event.getType();
    if (!COMPLETED.equals(type) && !EVENTS.containsKey(type) && !RETURNS.contains(type)) {
      return Optional.empty();
    }
    StripeObject about;
    try {
      // Also when the account's version of the API is another one than the library's.
      about = event.getDataObjectDeserializer().deserializeUnsafe();
    } catch (EventDataObjectDeserializationException _) {
      // Without the cause, which repeats what was sent, such as names and addresses.
      throw new IllegalStateException("Stripe announced something unreadable");
    }
    if (RETURNS.contains(type)) {
      return Optional.of(new Event(event.getId(), type, null, paymentOf(about)));
    }
    var page = (com.stripe.model.checkout.Session) about;
    Outcome outcome = EVENTS.getOrDefault(type, outcome(page));
    return Optional.of(new Event(event.getId(), type, session(page, outcome), null));
  }

  private static String paymentOf(StripeObject about) {
    return switch (about) {
      case Charge charge -> charge.getPaymentIntent();
      case Refund refund -> refund.getPaymentIntent();
      case com.stripe.model.Dispute dispute -> dispute.getPaymentIntent();
      default -> null;
    };
  }

  private SessionCreateParams page(CustomerOrder order) {
    String currency = order.amounts().total().currency();
    if (!CURRENCIES.contains(currency)) {
      throw new RuleViolationException(
          "currency_not_payable", "Cymbals priced in " + currency + " can't be paid online");
    }
    boolean english = "en".equals(order.contact().language());
    SessionCreateParams.Builder page =
        SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            .setUiMode(SessionCreateParams.UiMode.HOSTED_PAGE)
            .setLocale(english ? SessionCreateParams.Locale.EN : SessionCreateParams.Locale.ES_419)
            .setIntegrationIdentifier(CHECKOUT)
            .setClientReferenceId(order.id().toString())
            .putMetadata(ORDER, order.id().toString())
            .putMetadata("order_number", order.number())
            .setPaymentIntentData(
                PaymentIntentData.builder()
                    .setDescription(order.number())
                    .putMetadata(ORDER, order.id().toString())
                    .putMetadata("order_number", order.number())
                    .build())
            // Whoever pays sees exactly the amount and currency of the shop.
            .setAdaptivePricing(AdaptivePricing.builder().setEnabled(false).build())
            .setExpiresAt(order.checkout().expiresAt().getEpochSecond())
            .setSuccessUrl(publicUrl + "/catalogo/pedidos/" + order.id())
            .setCancelUrl(publicUrl + "/catalogo/carrito?pago=cancelado")
            .setCustomText(
                CustomText.builder()
                    .setSubmit(
                        CustomText.Submit.builder()
                            .setMessage(
                                english
                                    ? "This pays for the cymbals only. Shipping is not included:"
                                        + " we will agree on it with you."
                                    : "Este pago es solo por los platillos. El envío no está"
                                        + " incluido: lo acordaremos contigo.")
                            .build())
                    .build());
    if (order.contact().email() != null) {
      page.setCustomerEmail(order.contact().email());
    }
    if (asksForAddress()) {
      page.setShippingAddressCollection(
          ShippingAddressCollection.builder()
              .addAllAllowedCountry(settings.allowedCountries())
              .build());
    }
    if (settings.tax()) {
      page.setAutomaticTax(AutomaticTax.builder().setEnabled(true).build());
    }
    order.lines().forEach(line -> page.addLineItem(item(line)));
    return page.build();
  }

  private LineItem item(OrderLine line) {
    ProductData.Builder product = ProductData.builder().setName(line.name());
    String picture = ShopPictures.of(publicUrl, line);
    if (!picture.isEmpty()) {
      product.addImage(picture);
    }
    PriceData.Builder price =
        PriceData.builder()
            .setCurrency(line.price().currency().toLowerCase(Locale.ROOT))
            .setUnitAmount(cents(line.price()));
    if (settings.tax()) {
      // Whoever pays sees the price of the shop. The tax is a part of it.
      price.setTaxBehavior(PriceData.TaxBehavior.INCLUSIVE);
      product.setTaxCode(settings.taxCode());
    }
    return LineItem.builder()
        .setQuantity(1L)
        .setPriceData(price.setProductData(product.build()).build())
        .build();
  }

  /** Exact, never rounded: an amount with too many decimals would fail here. */
  static long cents(Money price) {
    return price.amount().movePointRight(2).longValueExact();
  }

  private interface Call {
    com.stripe.model.checkout.Session run() throws StripeException;
  }

  private static Session call(Call call) {
    try {
      return session(call.run());
    } catch (StripeException exception) {
      throw unavailable(exception);
    }
  }

  /** Stripe's own words can repeat what was sent, so only its codes are kept. */
  private static UnavailableException unavailable(StripeException exception) {
    return new UnavailableException(
        "Stripe answered %s %s, request %s"
            .formatted(exception.getStatusCode(), exception.getCode(), exception.getRequestId()));
  }

  private static Session session(com.stripe.model.checkout.Session page) {
    return session(page, outcome(page));
  }

  private static Session session(com.stripe.model.checkout.Session page, Outcome outcome) {
    return new Session(
        page.getId(),
        orderOf(page),
        page.getUrl(),
        outcome,
        page.getAmountTotal() == null || page.getCurrency() == null
            ? null
            : new Money(
                BigDecimal.valueOf(page.getAmountTotal(), 2),
                page.getCurrency().toUpperCase(Locale.ROOT)),
        tax(page),
        page.getPaymentIntent(),
        contact(page),
        delivery(page));
  }

  private static BigDecimal tax(com.stripe.model.checkout.Session page) {
    var settings = page.getAutomaticTax();
    var details = page.getTotalDetails();
    boolean known =
        settings != null
            && Boolean.TRUE.equals(settings.getEnabled())
            && "complete".equals(settings.getStatus())
            && details != null
            && details.getAmountTax() != null;
    return known ? BigDecimal.valueOf(details.getAmountTax(), 2) : null;
  }

  private static Outcome outcome(com.stripe.model.checkout.Session page) {
    if ("paid".equals(page.getPaymentStatus())) {
      return Outcome.PAID;
    }
    if ("expired".equals(page.getStatus())) {
      return Outcome.EXPIRED;
    }
    if (!"complete".equals(page.getStatus())) {
      return Outcome.OPEN;
    }
    PaymentIntent payment = page.getPaymentIntentObject();
    boolean over =
        payment != null
            && Set.of("requires_payment_method", "canceled").contains(payment.getStatus());
    return over ? Outcome.FAILED : Outcome.WAITING;
  }

  private static UUID orderOf(com.stripe.model.checkout.Session page) {
    String id = page.getMetadata() == null ? null : page.getMetadata().get(ORDER);
    try {
      return id == null ? null : UUID.fromString(id);
    } catch (IllegalArgumentException _) {
      return null;
    }
  }

  private static Contact contact(com.stripe.model.checkout.Session page) {
    var person = page.getCustomerDetails();
    return person == null
        ? new Contact(null, null, null)
        : new Contact(person.getEmail(), person.getName(), null);
  }

  private static Delivery delivery(com.stripe.model.checkout.Session page) {
    var collected = page.getCollectedInformation();
    var shipping = collected == null ? null : collected.getShippingDetails();
    if (shipping == null || shipping.getAddress() == null) {
      return Delivery.UNKNOWN;
    }
    Address address = shipping.getAddress();
    String phone = page.getCustomerDetails() == null ? null : page.getCustomerDetails().getPhone();
    List<String> lines =
        Stream.of(
                shipping.getName(),
                address.getLine1(),
                address.getLine2(),
                joined(address.getPostalCode(), address.getCity()),
                address.getState(),
                address.getCountry())
            .filter(each -> each != null && !each.isBlank())
            .toList();
    return new Delivery(shipping.getName(), phone, lines);
  }

  private static String joined(String... parts) {
    return String.join(
        " ", Stream.of(parts).filter(each -> each != null && !each.isBlank()).toList());
  }
}
