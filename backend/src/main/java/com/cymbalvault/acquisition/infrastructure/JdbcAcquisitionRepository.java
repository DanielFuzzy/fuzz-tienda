package com.cymbalvault.acquisition.infrastructure;

import com.cymbalvault.acquisition.domain.Acquisition;
import com.cymbalvault.acquisition.domain.AcquisitionDetails;
import com.cymbalvault.acquisition.domain.AcquisitionRepository;
import com.cymbalvault.acquisition.domain.AcquisitionSource;
import com.cymbalvault.acquisition.domain.Conversion;
import com.cymbalvault.acquisition.domain.Cost;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAcquisitionRepository implements AcquisitionRepository {

  private final JdbcClient jdbc;

  JdbcAcquisitionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Acquisition acquisition) {
    details(
            jdbc.sql(
                """
                insert into acquisition.record
                    (id, cymbal_id, source, source_name, acquired_on, currency, price, shipping,
                     fees_and_taxes, seller, listing_url, advertised_condition, notes, recorded_at,
                     version)
                values
                    (:id, :cymbal, :source, :sourceName, :acquiredOn, :currency, :price, :shipping,
                     :fees, :seller, :url, :advertised, :notes, :recordedAt, 0)
                """),
            acquisition)
        .param("cymbal", acquisition.cymbalId())
        .param("recordedAt", utc(acquisition.recordedAt()))
        .update();
  }

  @Override
  public void save(Acquisition acquisition) {
    int changed =
        details(
                jdbc.sql(
                    """
                    update acquisition.record set
                        source = :source, source_name = :sourceName, acquired_on = :acquiredOn,
                        currency = :currency, price = :price, shipping = :shipping,
                        fees_and_taxes = :fees, seller = :seller, listing_url = :url,
                        advertised_condition = :advertised, notes = :notes,
                        removed_at = :removedAt, version = version + 1
                    where id = :id and version = :version
                    """),
                acquisition)
            .param("removedAt", utc(acquisition.removedAt()))
            .param("version", acquisition.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException(
          "Acquisition " + acquisition.id() + " has changed");
    }
  }

  private static StatementSpec details(StatementSpec statement, Acquisition acquisition) {
    AcquisitionDetails details = acquisition.details();
    return statement
        .param("id", acquisition.id())
        .param("source", details.source().name())
        .param("sourceName", details.sourceName())
        .param("acquiredOn", details.acquiredOn())
        .param("currency", details.cost().currency())
        .param("price", details.cost().price())
        .param("shipping", details.cost().shipping())
        .param("fees", details.cost().feesAndTaxes())
        .param("seller", details.seller())
        .param("url", details.listingUrl())
        .param("advertised", details.advertisedCondition())
        .param("notes", details.notes());
  }

  @Override
  public Optional<Acquisition> findById(UUID id) {
    return jdbc.sql("select * from acquisition.record where removed_at is null and id = :id")
        .param("id", id)
        .query(JdbcAcquisitionRepository::acquisition)
        .optional();
  }

  @Override
  public List<Acquisition> findAll() {
    return jdbc.sql(
            """
            select * from acquisition.record where removed_at is null
            order by acquired_on desc nulls last, recorded_at desc, id
            """)
        .query(JdbcAcquisitionRepository::acquisition)
        .list();
  }

  @Override
  public void saveConversion(UUID acquisitionId, Conversion conversion) {
    jdbc.sql(
            """
            insert into acquisition.conversion
                (acquisition_id, source_amount, source_currency, acquired_on, target_currency,
                 target_amount, rate, rate_date, rate_source, problem)
            values
                (:id, :sourceAmount, :sourceCurrency, :acquiredOn, :target, :targetAmount, :rate,
                 :rateDate, :rateSource, :problem)
            on conflict (acquisition_id, target_currency) do update set
                source_amount = excluded.source_amount, source_currency = excluded.source_currency,
                acquired_on = excluded.acquired_on, target_amount = excluded.target_amount,
                rate = excluded.rate, rate_date = excluded.rate_date,
                rate_source = excluded.rate_source, problem = excluded.problem
            """)
        .param("id", acquisitionId)
        .param("sourceAmount", conversion.source().amount())
        .param("sourceCurrency", conversion.source().currency())
        .param("acquiredOn", conversion.acquiredOn())
        .param("target", conversion.targetCurrency())
        .param("targetAmount", conversion.succeeded() ? conversion.result().amount() : null)
        .param("rate", conversion.rate())
        .param("rateDate", conversion.rateDate())
        .param("rateSource", conversion.rateSource())
        .param("problem", conversion.problem())
        .update();
  }

  @Override
  public Map<UUID, Conversion> conversionsInto(String currency) {
    Map<UUID, Conversion> found = new HashMap<>();
    jdbc.sql("select * from acquisition.conversion where target_currency = :currency")
        .param("currency", currency)
        .query(rs -> {
          BigDecimal result = rs.getBigDecimal("target_amount");
          BigDecimal rate = rs.getBigDecimal("rate");
          found.put(
              rs.getObject("acquisition_id", UUID.class),
              new Conversion(
                  new Money(rs.getBigDecimal("source_amount"), rs.getString("source_currency")),
                  rs.getObject("acquired_on", LocalDate.class),
                  currency,
                  result == null ? null : new Money(result, currency),
                  rate == null ? null : rate.stripTrailingZeros(),
                  rs.getObject("rate_date", LocalDate.class),
                  rs.getString("rate_source"),
                  rs.getString("problem")));
        });
    return found;
  }

  private static Acquisition acquisition(ResultSet rs, int row) throws SQLException {
    return new Acquisition(
        rs.getObject("id", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        new AcquisitionDetails(
            AcquisitionSource.valueOf(rs.getString("source")),
            rs.getString("source_name"),
            rs.getObject("acquired_on", LocalDate.class),
            new Cost(
                rs.getString("currency"),
                rs.getBigDecimal("price"),
                rs.getBigDecimal("shipping"),
                rs.getBigDecimal("fees_and_taxes")),
            rs.getString("seller"),
            rs.getString("listing_url"),
            rs.getString("advertised_condition"),
            rs.getString("notes")),
        rs.getObject("recorded_at", OffsetDateTime.class).toInstant(),
        rs.getLong("version"));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
