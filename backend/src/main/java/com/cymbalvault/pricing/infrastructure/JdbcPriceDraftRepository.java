package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.pricing.domain.PriceDraft;
import com.cymbalvault.pricing.domain.PriceDraftRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcPriceDraftRepository implements PriceDraftRepository {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcPriceDraftRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void save(PriceDraft draft, Instant now) {
    jdbc.sql(
            """
            insert into pricing.draft (id, model_key, described, described_at)
            values (:id, :model, :described::jsonb, :now)
            on conflict (id) do update set model_key = excluded.model_key,
                described = excluded.described, described_at = excluded.described_at
            """)
        .param("id", draft.id())
        .param("model", draft.model().key())
        .param("described", json.writeValueAsString(draft))
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public Optional<PriceDraft> lock(UUID id) {
    return find(id, "for update");
  }

  @Override
  public Optional<PriceDraft> find(UUID id) {
    return find(id, "");
  }

  private Optional<PriceDraft> find(UUID id, String lock) {
    return jdbc.sql("select described from pricing.draft where id = :id " + lock)
        .param("id", id)
        .query((rs, _) -> json.readValue(rs.getString(1), PriceDraft.class))
        .optional();
  }

  @Override
  public List<UUID> ofModel(String modelKey) {
    // Always in the same order, because each of them gets locked.
    return jdbc.sql("select id from pricing.draft where model_key = :model order by id")
        .param("model", modelKey)
        .query(UUID.class)
        .list();
  }

  @Override
  public void hand(UUID draftId, UUID cymbalId) {
    for (String table : List.of("suggestion", "market_search", "comparable")) {
      jdbc.sql("update pricing." + table + " set cymbal_id = :cymbal where cymbal_id = :draft")
          .param("cymbal", cymbalId)
          .param("draft", draftId)
          .update();
    }
    jdbc.sql("delete from pricing.draft where id = :draft").param("draft", draftId).update();
  }
}
