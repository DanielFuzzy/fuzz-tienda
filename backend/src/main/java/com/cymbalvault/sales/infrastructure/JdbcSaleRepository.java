package com.cymbalvault.sales.infrastructure;

import com.cymbalvault.sales.domain.Sale;
import com.cymbalvault.sales.domain.Sale.Costs;
import com.cymbalvault.sales.domain.Sale.Details;
import com.cymbalvault.sales.domain.SaleRepository;
import com.cymbalvault.shared.domain.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSaleRepository implements SaleRepository {

  private final JdbcClient jdbc;

  JdbcSaleRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Sale sale) {
    write(
            """
            insert into sales.sale
                (id, cymbal_id, listing_id, sold_on, currency, price, fees, shipping, other_costs,
                 note, recorded_at, version)
            values
                (:id, :cymbal, :listing, :soldOn, :currency, :price, :fees, :shipping, :other,
                 :note, :recordedAt, :version)
            """,
            sale)
        .param("cymbal", sale.cymbalId())
        .param("listing", sale.listingId())
        .param("recordedAt", utc(sale.recordedAt()))
        .update();
  }

  @Override
  public void save(Sale sale) {
    requireChanged(
        sale,
        write(
                """
                update sales.sale set
                    sold_on = :soldOn, currency = :currency, price = :price, fees = :fees,
                    shipping = :shipping, other_costs = :other, note = :note, version = version + 1
                where id = :id and version = :version and removed_at is null
                """,
                sale)
            .update());
  }

  @Override
  public void remove(Sale sale, Instant now) {
    requireChanged(
        sale,
        jdbc.sql(
                """
                update sales.sale set removed_at = :now, version = version + 1
                where id = :id and version = :version and removed_at is null
                """)
            .param("id", sale.id())
            .param("version", sale.version())
            .param("now", utc(now))
            .update());
  }

  private static void requireChanged(Sale sale, int rows) {
    if (rows == 0) {
      throw new OptimisticLockingFailureException("Sale " + sale.id() + " has changed");
    }
  }

  private JdbcClient.StatementSpec write(String sql, Sale sale) {
    Details details = sale.details();
    return jdbc.sql(sql)
        .param("id", sale.id())
        .param("version", sale.version())
        .param("soldOn", details.soldOn())
        .param("currency", details.price().currency())
        .param("price", details.price().amount())
        .param("fees", details.costs().fees())
        .param("shipping", details.costs().shipping())
        .param("other", details.costs().other())
        .param("note", details.note());
  }

  @Override
  public Optional<Sale> findById(UUID id) {
    return findAll().stream().filter(each -> each.id().equals(id)).findFirst();
  }

  @Override
  public List<Sale> findAll() {
    return jdbc.sql(
            "select * from sales.sale where removed_at is null order by sold_on desc, recorded_at desc")
        .query((rs, _) ->
            new Sale(
                rs.getObject("id", UUID.class),
                rs.getObject("cymbal_id", UUID.class),
                rs.getObject("listing_id", UUID.class),
                new Details(
                    rs.getObject("sold_on", LocalDate.class),
                    new Money(rs.getBigDecimal("price"), rs.getString("currency")),
                    new Costs(
                        rs.getBigDecimal("fees"),
                        rs.getBigDecimal("shipping"),
                        rs.getBigDecimal("other_costs")),
                    rs.getString("note")),
                rs.getObject("recorded_at", OffsetDateTime.class).toInstant(),
                rs.getLong("version")))
        .list();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
