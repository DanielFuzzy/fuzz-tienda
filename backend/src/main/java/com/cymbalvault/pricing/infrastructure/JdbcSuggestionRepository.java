package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.pricing.domain.Evidence;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketPrice;
import com.cymbalvault.pricing.domain.PriceDecision;
import com.cymbalvault.pricing.domain.PriceKind;
import com.cymbalvault.pricing.domain.PriceSuggestion;
import com.cymbalvault.pricing.domain.PriceSuggestion.Confidence;
import com.cymbalvault.pricing.domain.PriceSuggestion.Inputs;
import com.cymbalvault.pricing.domain.PriceSuggestion.Reason;
import com.cymbalvault.pricing.domain.SuggestionRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcSuggestionRepository implements SuggestionRepository {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcSuggestionRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void add(MarketPrice price) {
    jdbc.sql(
            """
            insert into pricing.comparable (id, cymbal_id, origin, market, kind, title, url, price, grade,
                seen_on, recorded_at)
            values (:id, :cymbal, :origin, :market, :kind, :title, :url, :price, :grade, :seenOn, :at)
            """)
        .param("id", price.id())
        .param("cymbal", price.cymbalId())
        .param("origin", price.origin().name())
        .param("market", price.market().name())
        .param("kind", price.kind().name())
        .param("title", price.title())
        .param("url", price.url())
        .param("price", price.price())
        .param("grade", price.grade())
        .param("seenOn", price.seenOn())
        .param("at", price.recordedAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public int replaceFound(Collection<UUID> cymbalIds, List<MarketPrice> found) {
    // Suggestions keep a copy of what they were based on.
    jdbc.sql(
            """
            delete from pricing.comparable
            where cymbal_id in (:cymbals) and origin <> 'ENTERED' and removed_at is null
            """)
        .param("cymbals", cymbalIds)
        .update();
    Set<String> removed =
        Set.copyOf(
            jdbc.sql(
                    """
                    select url || ' ' || title from pricing.comparable
                    where cymbal_id in (:cymbals) and origin <> 'ENTERED'
                    """)
                .param("cymbals", cymbalIds)
                .query(String.class)
                .list());
    List<MarketPrice> kept =
        found.stream().filter(each -> !removed.contains(each.url() + ' ' + each.title())).toList();
    kept.forEach(this::add);
    return kept.size();
  }

  @Override
  public boolean removePrice(UUID id, Instant now) {
    return jdbc.sql(
                """
                update pricing.comparable set removed_at = :now
                where id = :id and removed_at is null
                """)
            .param("id", id)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .update()
        > 0;
  }

  @Override
  public List<MarketPrice> pricesFor(Collection<UUID> cymbalIds) {
    if (cymbalIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            select * from pricing.comparable where cymbal_id in (:cymbals) and removed_at is null
            order by seen_on desc, recorded_at desc
            """)
        .param("cymbals", cymbalIds)
        .query((rs, _) ->
            new MarketPrice(
                rs.getObject("id", UUID.class),
                rs.getObject("cymbal_id", UUID.class),
                MarketPrice.Origin.valueOf(rs.getString("origin")),
                Market.valueOf(rs.getString("market")),
                PriceKind.valueOf(rs.getString("kind")),
                rs.getString("title"),
                rs.getString("url"),
                rs.getBigDecimal("price"),
                rs.getString("grade"),
                rs.getObject("seen_on", LocalDate.class),
                instant(rs, "recorded_at")))
        .list();
  }

  @Override
  public void add(PriceSuggestion suggestion) {
    jdbc.sql(
            """
            insert into pricing.suggestion (id, cymbal_id, market, suggested_at, method_version,
                lowest, price, highest, confidence, inputs, evidence, reasons)
            values (:id, :cymbal, :market, :at, :version, :lowest, :price, :highest, :confidence,
                :inputs::jsonb, :evidence::jsonb, :reasons::jsonb)
            """)
        .param("id", suggestion.id())
        .param("cymbal", suggestion.cymbalId())
        .param("market", suggestion.market().name())
        .param("at", suggestion.suggestedAt().atOffset(ZoneOffset.UTC))
        .param("version", suggestion.methodVersion())
        .param("lowest", suggestion.lowest())
        .param("price", suggestion.price())
        .param("highest", suggestion.highest())
        .param(
            "confidence", suggestion.confidence() == null ? null : suggestion.confidence().name())
        .param("inputs", json.writeValueAsString(suggestion.inputs()))
        .param("evidence", json.writeValueAsString(suggestion.evidence()))
        .param("reasons", json.writeValueAsString(suggestion.reasons()))
        .update();
  }

  @Override
  public Optional<PriceSuggestion> find(UUID id) {
    return jdbc.sql("select * from pricing.suggestion where id = :id")
        .param("id", id)
        .query((rs, _) -> suggestion(rs))
        .optional();
  }

  @Override
  public List<PriceSuggestion> suggestionsFor(UUID cymbalId) {
    return jdbc.sql(
            "select * from pricing.suggestion where cymbal_id = :cymbal order by suggested_at desc")
        .param("cymbal", cymbalId)
        .query((rs, _) -> suggestion(rs))
        .list();
  }

  @Override
  public List<PriceSuggestion> undecided() {
    return jdbc.sql(
            """
            select * from (
                select distinct on (cymbal_id, market) * from pricing.suggestion
                order by cymbal_id, market, suggested_at desc
            ) latest
            where not exists (select 1 from pricing.decision d where d.suggestion_id = latest.id)
            order by suggested_at desc, market
            """)
        .query((rs, _) -> suggestion(rs))
        .list();
  }

  @Override
  public boolean add(PriceDecision decision) {
    return jdbc.sql(
                """
                insert into pricing.decision (suggestion_id, kind, approved, decided_at)
                values (:suggestion, :kind, :approved, :at) on conflict do nothing
                """)
            .param("suggestion", decision.suggestionId())
            .param("kind", decision.kind().name())
            .param("approved", decision.approved())
            .param("at", decision.decidedAt().atOffset(ZoneOffset.UTC))
            .update()
        > 0;
  }

  @Override
  public Map<UUID, PriceDecision> decisionsFor(UUID cymbalId) {
    return jdbc
        .sql(
            """
            select d.* from pricing.decision d
            join pricing.suggestion s on s.id = d.suggestion_id where s.cymbal_id = :cymbal
            """)
        .param("cymbal", cymbalId)
        .query((rs, _) ->
            new PriceDecision(
                rs.getObject("suggestion_id", UUID.class),
                PriceDecision.Kind.valueOf(rs.getString("kind")),
                rs.getBigDecimal("approved"),
                instant(rs, "decided_at")))
        .list()
        .stream()
        .collect(Collectors.toMap(PriceDecision::suggestionId, Function.identity()));
  }

  private PriceSuggestion suggestion(ResultSet rs) throws SQLException {
    String confidence = rs.getString("confidence");
    return new PriceSuggestion(
        rs.getObject("id", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        Market.valueOf(rs.getString("market")),
        instant(rs, "suggested_at"),
        rs.getInt("method_version"),
        rs.getBigDecimal("lowest"),
        rs.getBigDecimal("price"),
        rs.getBigDecimal("highest"),
        confidence == null ? null : Confidence.valueOf(confidence),
        json.readValue(rs.getString("inputs"), Inputs.class),
        json.readValue(rs.getString("evidence"), new TypeReference<List<Evidence>>() {}),
        json.readValue(rs.getString("reasons"), new TypeReference<List<Reason>>() {}));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }
}
