package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.pricing.api.ApprovedPrices;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.shared.domain.Money;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcApprovedPrices implements ApprovedPrices {

  private static final Market MARKET = Market.MEXICO;

  private final JdbcClient jdbc;

  JdbcApprovedPrices(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<UUID, Money> inMexico(Collection<UUID> cymbalIds) {
    if (cymbalIds.isEmpty()) {
      return Map.of();
    }
    // A newer suggestion that waits for the owner hides what was approved before.
    return jdbc
        .sql(
            """
            select latest.cymbal_id, d.approved from (
                select distinct on (cymbal_id) id, cymbal_id from pricing.suggestion
                where market = :market and cymbal_id = any(:cymbals)
                order by cymbal_id, suggested_at desc
            ) latest
            join pricing.decision d on d.suggestion_id = latest.id
            where d.approved is not null
            """)
        .param("market", MARKET.name())
        .param("cymbals", cymbalIds.toArray(UUID[]::new))
        .query((rs, _) ->
            Map.entry(
                rs.getObject("cymbal_id", UUID.class),
                new Money(rs.getBigDecimal("approved"), MARKET.currency())))
        .list()
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }
}
