package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.pricing.domain.Likeness;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.OwnPrice;
import com.cymbalvault.pricing.domain.OwnPriceRepository;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOwnPriceRepository implements OwnPriceRepository {

  private final JdbcClient jdbc;

  JdbcOwnPriceRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void save(OwnPrice price) {
    Likeness.Known cymbal = price.cymbal();
    jdbc.sql(
            """
            insert into pricing.own_price (id, market, price, manufacturer, product_line,
                model_name, type, diameter_inches, set_at)
            values (:id, :market, :price, :manufacturer, :line, :model, :type, :diameter, :at)
            on conflict (id) do update set market = excluded.market, price = excluded.price,
                manufacturer = excluded.manufacturer, product_line = excluded.product_line,
                model_name = excluded.model_name, type = excluded.type,
                diameter_inches = excluded.diameter_inches, set_at = excluded.set_at
            """)
        .param("id", price.id())
        .param("market", price.market().name())
        .param("price", price.price())
        .param("manufacturer", cymbal.manufacturer())
        .param("line", cymbal.productLine())
        .param("model", cymbal.modelName())
        .param("type", cymbal.type())
        .param("diameter", cymbal.diameterInches(), Types.NUMERIC)
        .param("at", price.setAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void remove(UUID id) {
    jdbc.sql("delete from pricing.own_price where id = :id").param("id", id).update();
  }

  @Override
  public List<OwnPrice> all() {
    return jdbc.sql("select * from pricing.own_price order by set_at desc, id")
        .query((rs, _) ->
            new OwnPrice(
                rs.getObject("id", UUID.class),
                Market.valueOf(rs.getString("market")),
                rs.getBigDecimal("price"),
                new Likeness.Known(
                    rs.getString("manufacturer"),
                    rs.getString("product_line"),
                    rs.getString("model_name"),
                    rs.getString("type"),
                    rs.getBigDecimal("diameter_inches")),
                rs.getObject("set_at", OffsetDateTime.class).toInstant()))
        .list();
  }
}
