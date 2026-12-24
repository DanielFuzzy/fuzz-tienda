package com.cymbalvault.valuation.infrastructure;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.domain.Confidence;
import com.cymbalvault.valuation.domain.Conversion;
import com.cymbalvault.valuation.domain.MarketListing;
import com.cymbalvault.valuation.domain.Valuation;
import com.cymbalvault.valuation.domain.ValuationMethod;
import com.cymbalvault.valuation.domain.ValuationRepository;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcValuationRepository implements ValuationRepository {

  private final JdbcClient jdbc;

  JdbcValuationRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Valuation valuation) {
    Valuation.Details details = valuation.details();
    jdbc.sql(
            """
            insert into valuation.estimate
                (id, cymbal_id, amount, currency, valued_on, method, confidence, notes, recorded_at)
            values
                (:id, :cymbal, :amount, :currency, :valuedOn, :method, :confidence, :notes,
                 :recordedAt)
            """)
        .param("id", valuation.id())
        .param("cymbal", valuation.cymbalId())
        .param("amount", details.amount().amount())
        .param("currency", details.amount().currency())
        .param("valuedOn", details.valuedOn())
        .param("method", details.method().name())
        .param("confidence", details.confidence().name())
        .param("notes", details.notes())
        .param("recordedAt", utc(valuation.recordedAt()))
        .update();
    int position = 0;
    for (MarketListing listing : details.listings()) {
      jdbc.sql(
              """
              insert into valuation.market_listing
                  (estimate_id, position, title, url, kind, price, currency, seen_on)
              values (:id, :position, :title, :url, :kind, :price, :currency, :seenOn)
              """)
          .param("id", valuation.id())
          .param("position", position++)
          .param("title", listing.title())
          .param("url", listing.url())
          .param("kind", listing.kind().name())
          .param("price", listing.price().amount())
          .param("currency", listing.price().currency())
          .param("seenOn", listing.seenOn())
          .update();
    }
  }

  @Override
  public void remove(UUID id, Instant now) {
    jdbc.sql("update valuation.estimate set removed_at = :now where id = :id")
        .param("now", utc(now))
        .param("id", id)
        .update();
  }

  @Override
  public Optional<Valuation> findById(UUID id) {
    return findAll().stream().filter(each -> each.id().equals(id)).findFirst();
  }

  @Override
  public List<Valuation> findAll() {
    Map<UUID, List<MarketListing>> listings = new HashMap<>();
    jdbc.sql("select * from valuation.market_listing order by estimate_id, position")
        .query(rs -> {
          listings
              .computeIfAbsent(rs.getObject("estimate_id", UUID.class), _ -> new ArrayList<>())
              .add(listing(rs));
        });
    return jdbc.sql(
            """
            select * from valuation.estimate where removed_at is null
            order by valued_on desc, recorded_at desc, id
            """)
        .query((rs, _) -> {
          UUID id = rs.getObject("id", UUID.class);
          return valuation(rs, id, listings.getOrDefault(id, List.of()));
        })
        .list();
  }

  @Override
  public void saveConversion(UUID valuationId, Conversion conversion) {
    jdbc.sql(
            """
            insert into valuation.conversion
                (estimate_id, target_currency, target_amount, rate, rate_date, rate_source, problem)
            values (:id, :target, :amount, :rate, :rateDate, :rateSource, :problem)
            on conflict (estimate_id, target_currency) do update set
                target_amount = excluded.target_amount, rate = excluded.rate,
                rate_date = excluded.rate_date, rate_source = excluded.rate_source,
                problem = excluded.problem
            """)
        .param("id", valuationId)
        .param("target", conversion.targetCurrency())
        .param("amount", conversion.succeeded() ? conversion.result().amount() : null)
        .param("rate", conversion.rate())
        .param("rateDate", conversion.rateDate())
        .param("rateSource", conversion.rateSource())
        .param("problem", conversion.problem())
        .update();
  }

  @Override
  public Map<UUID, Conversion> conversionsInto(String currency) {
    Map<UUID, Conversion> found = new HashMap<>();
    jdbc.sql("select * from valuation.conversion where target_currency = :currency")
        .param("currency", currency)
        .query(rs -> {
          BigDecimal result = rs.getBigDecimal("target_amount");
          BigDecimal rate = rs.getBigDecimal("rate");
          found.put(
              rs.getObject("estimate_id", UUID.class),
              new Conversion(
                  currency,
                  result == null ? null : new Money(result, currency),
                  rate == null ? null : rate.stripTrailingZeros(),
                  rs.getObject("rate_date", LocalDate.class),
                  rs.getString("rate_source"),
                  rs.getString("problem")));
        });
    return found;
  }

  private static Valuation valuation(ResultSet rs, UUID id, List<MarketListing> listings)
      throws SQLException {
    return new Valuation(
        id,
        rs.getObject("cymbal_id", UUID.class),
        new Valuation.Details(
            new Money(rs.getBigDecimal("amount"), rs.getString("currency")),
            rs.getObject("valued_on", LocalDate.class),
            ValuationMethod.valueOf(rs.getString("method")),
            Confidence.valueOf(rs.getString("confidence")),
            listings,
            rs.getString("notes")),
        rs.getObject("recorded_at", OffsetDateTime.class).toInstant());
  }

  private static MarketListing listing(ResultSet rs) throws SQLException {
    return new MarketListing(
        rs.getString("title"),
        rs.getString("url"),
        MarketListing.Kind.valueOf(rs.getString("kind")),
        new Money(rs.getBigDecimal("price"), rs.getString("currency")),
        rs.getObject("seen_on", LocalDate.class));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
