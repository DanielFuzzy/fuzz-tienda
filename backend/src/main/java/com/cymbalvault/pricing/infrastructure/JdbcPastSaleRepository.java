package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.PastSale;
import com.cymbalvault.pricing.domain.PastSaleRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPastSaleRepository implements PastSaleRepository {

  private final JdbcClient jdbc;

  JdbcPastSaleRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(PastSale sale) {
    return jdbc.sql(
                """
                insert into pricing.past_sale (id, model_id, title, source_row, market, sold_on,
                    price, grade, bought_on, paid, recorded_at)
                values (:id, :model, :title, :row, :market, :soldOn, :price, :grade, :boughtOn,
                    :paid, :at)
                on conflict do nothing
                """)
            .param("id", sale.id())
            .param("model", sale.modelId())
            .param("title", sale.title())
            .param("row", sale.sourceRow())
            .param("market", sale.market().name())
            .param("soldOn", sale.soldOn())
            .param("price", sale.price())
            .param("grade", sale.grade())
            .param("boughtOn", sale.boughtOn())
            .param("paid", sale.paid())
            .param("at", sale.recordedAt().atOffset(ZoneOffset.UTC))
            .update()
        > 0;
  }

  @Override
  public boolean remove(UUID id, Instant now) {
    return jdbc.sql(
                """
                update pricing.past_sale set removed_at = :now
                where id = :id and removed_at is null
                """)
            .param("id", id)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .update()
        > 0;
  }

  @Override
  public List<PastSale> all() {
    return jdbc.sql(
            """
            select * from pricing.past_sale where removed_at is null
            order by sold_on desc, recorded_at desc
            """)
        .query((rs, _) -> sale(rs))
        .list();
  }

  @Override
  public List<PastSale> ofModel(UUID modelId) {
    return jdbc.sql(
            """
            select * from pricing.past_sale where model_id = :model and removed_at is null
            order by sold_on desc, recorded_at desc
            """)
        .param("model", modelId)
        .query((rs, _) -> sale(rs))
        .list();
  }

  private static PastSale sale(ResultSet rs) throws SQLException {
    return new PastSale(
        rs.getObject("id", UUID.class),
        rs.getObject("model_id", UUID.class),
        rs.getString("title"),
        rs.getString("source_row"),
        Market.valueOf(rs.getString("market")),
        rs.getObject("sold_on", LocalDate.class),
        rs.getBigDecimal("price"),
        rs.getString("grade"),
        rs.getObject("bought_on", LocalDate.class),
        rs.getBigDecimal("paid"),
        rs.getObject("recorded_at", OffsetDateTime.class).toInstant());
  }
}
