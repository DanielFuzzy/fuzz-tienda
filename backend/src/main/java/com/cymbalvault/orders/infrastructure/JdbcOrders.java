package com.cymbalvault.orders.infrastructure;

import com.cymbalvault.orders.domain.CustomerOrder;
import com.cymbalvault.orders.domain.CustomerOrder.Amounts;
import com.cymbalvault.orders.domain.CustomerOrder.Checkout;
import com.cymbalvault.orders.domain.CustomerOrder.Contact;
import com.cymbalvault.orders.domain.CustomerOrder.Delivery;
import com.cymbalvault.orders.domain.CustomerOrder.Dispute;
import com.cymbalvault.orders.domain.CustomerOrder.Problem;
import com.cymbalvault.orders.domain.CustomerOrder.Returns;
import com.cymbalvault.orders.domain.CustomerOrder.Shipment;
import com.cymbalvault.orders.domain.NoticeKind;
import com.cymbalvault.orders.domain.OrderLine;
import com.cymbalvault.orders.domain.Orders;
import com.cymbalvault.orders.domain.Payment;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOrders implements Orders {

  /** Time for the announcement to arrive before somebody asks. */
  private static final Duration GRACE = Duration.ofMinutes(2);

  private static final Duration ASK_AGAIN = Duration.ofMinutes(10);

  /** Cash can take days, and the announcement usually comes first. */
  private static final Duration ASK_ABOUT_CASH = Duration.ofHours(6);

  private final JdbcClient jdbc;

  JdbcOrders(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void lockAccount(UUID accountId) {
    jdbc.sql("select 1 from (select pg_advisory_xact_lock(hashtextextended(:key, 0))) l")
        .param("key", "orders.account:" + accountId)
        .query(Integer.class)
        .single();
  }

  @Override
  public void add(CustomerOrder order) {
    jdbc.sql(
            """
            insert into orders.customer_order (id, number, account_id, contact_email, contact_name,
                language, live, currency, subtotal, shipping, tax, total, payment,
                checkout_expires_at, created_at)
            values (:id, :number, :account, :email, :name, :language, :live, :currency, :subtotal,
                :shipping, :tax, :total, :payment, :expires, :created)
            """)
        .param("id", order.id())
        .param("number", order.number())
        .param("account", order.accountId())
        .param("email", order.contact().email())
        .param("name", order.contact().name())
        .param("language", order.contact().language())
        .param("live", order.live())
        .param("currency", order.amounts().total().currency())
        .param("subtotal", order.amounts().subtotal().amount())
        .param("shipping", order.amounts().shipping())
        .param("tax", order.amounts().tax())
        .param("total", order.amounts().total().amount())
        .param("payment", order.payment().name())
        .param("expires", utc(order.checkout().expiresAt()))
        .param("created", utc(order.createdAt()))
        .update();
    int position = 0;
    for (OrderLine line : order.lines()) {
      jdbc.sql(
              """
              insert into orders.line (order_id, position, cymbal_id, name, unit_price, quantity,
                  photo_id)
              values (:order, :position, :cymbal, :name, :price, 1, :photo)
              """)
          .param("order", order.id())
          .param("position", position++)
          .param("cymbal", line.cymbalId())
          .param("name", line.name())
          .param("price", line.price().amount())
          .param("photo", line.photoId())
          .update();
    }
  }

  /** What was ordered and for how much is never written again. The tax is only known later. */
  @Override
  public void save(CustomerOrder order) {
    Shipment shipment = order.shipment();
    jdbc.sql(
            """
            update orders.customer_order set
                contact_email = :email, contact_name = :name, payment = :payment,
                problem = :problem, session_id = :session, session_url = :url,
                payment_intent_id = :intent, paid_at = :paid, ship_name = :shipName,
                ship_phone = :shipPhone, ship_address = :address, carrier = :carrier,
                tracking = :tracking, tracking_url = :trackingUrl, shipped_at = :shipped,
                refunded = :refunded, dispute = :dispute, returns_known_at = :known,
                tax = :tax
            where id = :id
            """)
        .param("id", order.id())
        .param("email", order.contact().email())
        .param("name", order.contact().name())
        .param("payment", order.payment().name())
        .param("problem", order.problem() == null ? null : order.problem().name())
        .param("session", order.checkout().sessionId())
        .param("url", order.checkout().url())
        .param("intent", order.checkout().paymentIntentId())
        .param("paid", order.paidAt() == null ? null : utc(order.paidAt()))
        .param("shipName", order.delivery().name())
        .param("shipPhone", order.delivery().phone())
        .param("address", order.delivery().address().toArray(String[]::new))
        .param("carrier", shipment == null ? null : shipment.carrier())
        .param("tracking", shipment == null ? null : shipment.tracking())
        .param("trackingUrl", shipment == null ? null : shipment.trackingUrl())
        .param("shipped", shipment == null ? null : utc(shipment.shippedAt()))
        .param("tax", order.amounts().tax())
        .param("refunded", order.returns().refunded())
        .param(
            "dispute", order.returns().dispute() == null ? null : order.returns().dispute().name())
        .param("known", order.returns().knownAt() == null ? null : utc(order.returns().knownAt()))
        .update();
  }

  @Override
  public Optional<CustomerOrder> find(UUID id) {
    return query("where id = :value", id).stream().findFirst();
  }

  @Override
  public Optional<CustomerOrder> findAndLock(UUID id) {
    return query("where id = :value for update", id).stream().findFirst();
  }

  @Override
  public Optional<CustomerOrder> ofPayment(String paymentIntentId) {
    return jdbc.sql("select id from orders.customer_order where payment_intent_id = :payment")
        .param("payment", paymentIntentId)
        .query(UUID.class)
        .optional()
        .flatMap(this::find);
  }

  @Override
  public Optional<CustomerOrder> payableOf(UUID accountId) {
    return query("where account_id = :value and payment in ('STARTING', 'OPEN')", accountId)
        .stream()
        .findFirst();
  }

  @Override
  public List<CustomerOrder> of(UUID accountId) {
    return query("where account_id = :value order by created_at desc", accountId);
  }

  @Override
  public List<CustomerOrder> all() {
    return query("where :value::uuid is null order by created_at desc", null);
  }

  @Override
  public void forget(UUID accountId) {
    jdbc.sql(
            """
            update orders.customer_order set account_id = null,
                contact_email = case when payment in ('FAILED', 'EXPIRED') then null
                    else contact_email end,
                contact_name = case when payment in ('FAILED', 'EXPIRED') then null
                    else contact_name end
            where account_id = :account
            """)
        .param("account", accountId)
        .update();
  }

  @Override
  public List<UUID> overdue(Instant now, int most) {
    return jdbc.sql(
            """
            select id from orders.customer_order
            where problem is null and (
                (payment in ('STARTING', 'OPEN') and checkout_expires_at < :late
                    and (checked_at is null or checked_at < :again))
                or (payment = 'PROCESSING' and checkout_expires_at < :late
                    and (checked_at is null or checked_at < :cash)))
            order by checkout_expires_at limit :most
            for update skip locked
            """)
        .param("late", utc(now.minus(GRACE)))
        .param("again", utc(now.minus(ASK_AGAIN)))
        .param("cash", utc(now.minus(ASK_ABOUT_CASH)))
        .param("most", most)
        .query(UUID.class)
        .list();
  }

  @Override
  public void checked(UUID id, Instant now) {
    jdbc.sql("update orders.customer_order set checked_at = :now where id = :id")
        .param("now", utc(now))
        .param("id", id)
        .update();
  }

  @Override
  public boolean firstTime(String eventId, String type, Instant now) {
    return jdbc.sql(
                """
                insert into orders.stripe_event (id, type, received_at) values (:id, :type, :now)
                on conflict do nothing
                """)
            .param("id", eventId)
            .param("type", type)
            .param("now", utc(now))
            .update()
        == 1;
  }

  @Override
  public Optional<UUID> addNotice(UUID orderId, NoticeKind kind, Instant now) {
    return jdbc.sql(
            """
            insert into orders.notice (id, order_id, kind, created_at)
            values (:id, :order, :kind, :now)
            on conflict do nothing returning id
            """)
        .param("id", UUID.randomUUID())
        .param("order", orderId)
        .param("kind", kind.name())
        .param("now", utc(now))
        .query(UUID.class)
        .optional();
  }

  @Override
  public Optional<Notice> notice(UUID id) {
    return jdbc.sql(
            "select id, order_id, kind, done_at from orders.notice where id = :id for update")
        .param("id", id)
        .query((rs, _) ->
            new Notice(
                rs.getObject("id", UUID.class),
                rs.getObject("order_id", UUID.class),
                NoticeKind.valueOf(rs.getString("kind")),
                rs.getObject("done_at") != null))
        .optional();
  }

  @Override
  public void noticeDone(UUID id, Instant now) {
    jdbc.sql("update orders.notice set done_at = :now where id = :id")
        .param("now", utc(now))
        .param("id", id)
        .update();
  }

  private record Line(UUID orderId, String name, UUID cymbalId, BigDecimal price, UUID photoId) {}

  private List<CustomerOrder> query(String condition, UUID value) {
    List<CustomerOrder> found =
        jdbc.sql("select * from orders.customer_order " + condition)
            .param("value", value)
            .query((rs, _) -> order(rs))
            .list();
    if (found.isEmpty()) {
      return found;
    }
    Map<UUID, List<Line>> lines =
        jdbc
            .sql(
                """
                select order_id, name, cymbal_id, unit_price, photo_id from orders.line
                where order_id = any(:orders) order by order_id, position
                """)
            .param("orders", found.stream().map(CustomerOrder::id).toArray(UUID[]::new))
            .query((rs, _) ->
                new Line(
                    rs.getObject("order_id", UUID.class),
                    rs.getString("name"),
                    rs.getObject("cymbal_id", UUID.class),
                    rs.getBigDecimal("unit_price"),
                    rs.getObject("photo_id", UUID.class)))
            .list()
            .stream()
            .collect(Collectors.groupingBy(Line::orderId));
    return found.stream().map(each -> withLines(each, lines.get(each.id()))).toList();
  }

  private static CustomerOrder withLines(CustomerOrder order, List<Line> lines) {
    String currency = order.amounts().total().currency();
    return new CustomerOrder(
        order.id(),
        order.number(),
        order.accountId(),
        order.contact(),
        order.live(),
        lines.stream()
            .map(each ->
                new OrderLine(
                    each.cymbalId(), each.name(), money(each.price(), currency), each.photoId()))
            .toList(),
        order.amounts(),
        order.payment(),
        order.problem(),
        order.checkout(),
        order.delivery(),
        order.shipment(),
        order.returns(),
        order.createdAt(),
        order.paidAt());
  }

  private static CustomerOrder order(ResultSet rs) throws SQLException {
    String currency = rs.getString("currency");
    String problem = rs.getString("problem");
    String dispute = rs.getString("dispute");
    Instant shipped = instant(rs, "shipped_at");
    return new CustomerOrder(
        rs.getObject("id", UUID.class),
        rs.getString("number"),
        rs.getObject("account_id", UUID.class),
        new Contact(
            rs.getString("contact_email"), rs.getString("contact_name"), rs.getString("language")),
        rs.getBoolean("live"),
        List.of(),
        new Amounts(
            money(rs.getBigDecimal("subtotal"), currency),
            rs.getBigDecimal("shipping"),
            rs.getBigDecimal("tax"),
            money(rs.getBigDecimal("total"), currency)),
        Payment.valueOf(rs.getString("payment")),
        problem == null ? null : Problem.valueOf(problem),
        new Checkout(
            rs.getString("session_id"),
            rs.getString("session_url"),
            rs.getString("payment_intent_id"),
            instant(rs, "checkout_expires_at")),
        new Delivery(
            rs.getString("ship_name"),
            rs.getString("ship_phone"),
            List.of((String[]) rs.getArray("ship_address").getArray())),
        shipped == null
            ? null
            : new Shipment(
                rs.getString("carrier"),
                rs.getString("tracking"),
                rs.getString("tracking_url"),
                shipped),
        new Returns(
            rs.getBigDecimal("refunded").stripTrailingZeros(),
            dispute == null ? null : Dispute.valueOf(dispute),
            instant(rs, "returns_known_at")),
        instant(rs, "created_at"),
        instant(rs, "paid_at"));
  }

  private static Money money(BigDecimal amount, String currency) {
    return new Money(amount.stripTrailingZeros(), currency);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
    return at == null ? null : at.toInstant();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
