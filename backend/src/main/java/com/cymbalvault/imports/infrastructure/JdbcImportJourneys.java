package com.cymbalvault.imports.infrastructure;

import com.cymbalvault.imports.domain.ImportCosts;
import com.cymbalvault.imports.domain.ImportJourney;
import com.cymbalvault.imports.domain.ImportJourney.Cancellation;
import com.cymbalvault.imports.domain.ImportJourney.Numbers;
import com.cymbalvault.imports.domain.ImportJourney.Receipt;
import com.cymbalvault.imports.domain.ImportJourneys;
import com.cymbalvault.imports.domain.ImportStep;
import com.cymbalvault.shared.domain.ConflictException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Repository;

@Repository
class JdbcImportJourneys implements ImportJourneys {

  private final JdbcClient jdbc;

  JdbcImportJourneys(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(ImportJourney journey) {
    ImportCosts expected = journey.expected();
    try {
      changeable(
              jdbc.sql(
                  """
                  insert into imports.journey
                      (id, offer_id, created_at, expected_price, expected_shipping,
                       expected_sales_tax, expected_fee, expected_import_tax, expected_iva,
                       name, order_number, note, price, shipping, sales_tax, fee, import_tax, iva,
                       other, carrier, tracking_number, operation_number, estafeta_number,
                       receipt_asked_on, receipt_sent_on, cymbal_id, cancelled_on, cancel_reason)
                  values
                      (:id, :offer, :created, :expectedPrice, :expectedShipping,
                       :expectedSalesTax, :expectedFee, :expectedImportTax, :expectedIva,
                       :name, :order, :note, :price, :shipping, :salesTax, :fee, :importTax, :iva,
                       :other, :carrier, :tracking, :operation, :estafeta,
                       :asked, :sent, :cymbal, :cancelled, :reason)
                  """),
              journey)
          .param("offer", journey.offerId())
          .param("created", journey.createdAt().atOffset(ZoneOffset.UTC))
          .param("expectedPrice", expected.price())
          .param("expectedShipping", expected.shipping())
          .param("expectedSalesTax", expected.salesTax())
          .param("expectedFee", expected.fee())
          .param("expectedImportTax", expected.importTax())
          .param("expectedIva", expected.iva())
          .update();
    } catch (DuplicateKeyException _) {
      throw new ConflictException(
          "import_followed_already", "You are following the purchase of this find already");
    }
    saveSteps(journey);
  }

  @Override
  public void save(ImportJourney journey) {
    int changed =
        changeable(
                jdbc.sql(
                    """
                    update imports.journey set
                        name = :name, order_number = :order, note = :note, price = :price,
                        shipping = :shipping, sales_tax = :salesTax, fee = :fee,
                        import_tax = :importTax, iva = :iva, other = :other, carrier = :carrier,
                        tracking_number = :tracking, operation_number = :operation,
                        estafeta_number = :estafeta, receipt_asked_on = :asked,
                        receipt_sent_on = :sent, cymbal_id = :cymbal, cancelled_on = :cancelled,
                        cancel_reason = :reason, version = version + 1
                    where id = :id and version = :version
                    """),
                journey)
            .param("version", journey.version())
            .update();
    if (changed == 0) {
      throw new ConflictException(
          "stale_version", "This purchase was changed in the meantime. Reload the page");
    }
    jdbc.sql("delete from imports.step where journey_id = :id").param("id", journey.id()).update();
    saveSteps(journey);
  }

  @Override
  public Optional<ImportJourney> find(UUID id) {
    Map<ImportStep, LocalDate> days = new EnumMap<>(ImportStep.class);
    jdbc.sql("select step, done_on from imports.step where journey_id = :id")
        .param("id", id)
        .query(rs -> {
          days.put(ImportStep.valueOf(rs.getString("step")), date(rs, "done_on"));
        });
    return jdbc.sql("select * from imports.journey where id = :id")
        .param("id", id)
        .query((rs, _) -> journey(rs, days))
        .optional();
  }

  @Override
  public List<ImportJourney> findAll() {
    Map<UUID, Map<ImportStep, LocalDate>> days = new HashMap<>();
    jdbc.sql("select journey_id, step, done_on from imports.step")
        .query(rs -> {
          days.computeIfAbsent(
                  rs.getObject("journey_id", UUID.class), _ -> new EnumMap<>(ImportStep.class))
              .put(ImportStep.valueOf(rs.getString("step")), date(rs, "done_on"));
        });
    return jdbc.sql("select * from imports.journey order by created_at desc, id")
        .query((rs, _) -> journey(rs, days.get(rs.getObject("id", UUID.class))))
        .list();
  }

  private void saveSteps(ImportJourney journey) {
    journey
        .days()
        .forEach((step, day) ->
            jdbc.sql(
                    "insert into imports.step (journey_id, step, done_on) values (:id, :step, :day)")
                .param("id", journey.id())
                .param("step", step.name())
                .param("day", day)
                .update());
  }

  private static StatementSpec changeable(StatementSpec statement, ImportJourney journey) {
    ImportCosts paid = journey.paid();
    Numbers numbers = journey.numbers();
    Cancellation cancelled = journey.cancellation();
    return statement
        .param("id", journey.id())
        .param("name", journey.name())
        .param("order", journey.orderNumber())
        .param("note", journey.note())
        .param("price", paid.price())
        .param("shipping", paid.shipping())
        .param("salesTax", paid.salesTax())
        .param("fee", paid.fee())
        .param("importTax", paid.importTax())
        .param("iva", paid.iva())
        .param("other", paid.other())
        .param("carrier", numbers.carrier())
        .param("tracking", numbers.tracking())
        .param("operation", numbers.operation())
        .param("estafeta", numbers.estafeta())
        .param("asked", journey.receipt().askedOn())
        .param("sent", journey.receipt().sentOn())
        .param("cymbal", journey.cymbalId())
        .param("cancelled", cancelled == null ? null : cancelled.on())
        .param("reason", cancelled == null ? null : cancelled.reason());
  }

  private static ImportJourney journey(ResultSet rs, Map<ImportStep, LocalDate> days)
      throws SQLException {
    LocalDate cancelled = date(rs, "cancelled_on");
    return new ImportJourney(
        rs.getObject("id", UUID.class),
        rs.getObject("offer_id", UUID.class),
        rs.getString("name"),
        rs.getString("order_number"),
        rs.getString("note"),
        new ImportCosts(
            rs.getBigDecimal("expected_price"),
            rs.getBigDecimal("expected_shipping"),
            rs.getBigDecimal("expected_sales_tax"),
            rs.getBigDecimal("expected_fee"),
            rs.getBigDecimal("expected_import_tax"),
            rs.getBigDecimal("expected_iva"),
            null),
        new ImportCosts(
            rs.getBigDecimal("price"),
            rs.getBigDecimal("shipping"),
            rs.getBigDecimal("sales_tax"),
            rs.getBigDecimal("fee"),
            rs.getBigDecimal("import_tax"),
            rs.getBigDecimal("iva"),
            rs.getBigDecimal("other")),
        days,
        new Numbers(
            rs.getString("carrier"),
            rs.getString("tracking_number"),
            rs.getString("operation_number"),
            rs.getString("estafeta_number")),
        new Receipt(date(rs, "receipt_asked_on"), date(rs, "receipt_sent_on")),
        rs.getObject("cymbal_id", UUID.class),
        cancelled == null ? null : new Cancellation(cancelled, rs.getString("cancel_reason")),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getLong("version"));
  }

  private static LocalDate date(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, LocalDate.class);
  }
}
