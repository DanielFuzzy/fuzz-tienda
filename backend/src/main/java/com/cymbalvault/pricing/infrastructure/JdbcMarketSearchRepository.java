package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketSearchRepository;
import com.cymbalvault.pricing.domain.MarketSearchRun;
import com.cymbalvault.pricing.domain.ModelIdentity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcMarketSearchRepository implements MarketSearchRepository {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcMarketSearchRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public boolean start(MarketSearchRun search) {
    return jdbc.sql(
                """
                insert into pricing.market_search (id, cymbal_id, model_key, model, market, asked,
                    requested_at, new_ones_too)
                values (:id, :cymbal, :key, :model::jsonb, :market, :asked, :at, :newOnes)
                on conflict do nothing
                """)
            .param("id", search.id())
            .param("cymbal", search.cymbalId())
            .param("key", search.model().key())
            .param("model", json.writeValueAsString(search.model()))
            .param("market", search.market().name())
            .param("asked", search.asked())
            .param("at", search.requestedAt().atOffset(ZoneOffset.UTC))
            .param("newOnes", search.newOnesToo())
            .update()
        > 0;
  }

  @Override
  public Optional<MarketSearchRun> find(UUID id) {
    return jdbc.sql("select * from pricing.market_search where id = :id")
        .param("id", id)
        .query((rs, _) -> search(rs))
        .optional();
  }

  @Override
  public Optional<MarketSearchRun> latest(String modelKey, Market market) {
    return jdbc.sql(
            """
            select * from pricing.market_search where model_key = :model and market = :market
            order by requested_at desc limit 1
            """)
        .param("model", modelKey)
        .param("market", market.name())
        .query((rs, _) -> search(rs))
        .optional();
  }

  @Override
  public void finish(UUID id, Instant now, boolean failed, int found) {
    jdbc.sql(
            """
            update pricing.market_search set finished_at = :now, failed = :failed, found = :found
            where id = :id and finished_at is null
            """)
        .param("id", id)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("failed", failed)
        .param("found", found)
        .update();
  }

  private MarketSearchRun search(ResultSet rs) throws SQLException {
    OffsetDateTime finished = rs.getObject("finished_at", OffsetDateTime.class);
    return new MarketSearchRun(
        rs.getObject("id", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        json.readValue(rs.getString("model"), ModelIdentity.class),
        Market.valueOf(rs.getString("market")),
        rs.getBoolean("asked"),
        rs.getObject("requested_at", OffsetDateTime.class).toInstant(),
        finished == null ? null : finished.toInstant(),
        rs.getBoolean("failed"),
        rs.getInt("found"),
        rs.getBoolean("new_ones_too"));
  }
}
