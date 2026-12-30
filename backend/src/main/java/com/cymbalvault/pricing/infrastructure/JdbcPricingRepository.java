package com.cymbalvault.pricing.infrastructure;

import com.cymbalvault.pricing.domain.Expense;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketRules;
import com.cymbalvault.pricing.domain.PricingRepository;
import com.cymbalvault.shared.domain.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPricingRepository implements PricingRepository {

  private final JdbcClient jdbc;

  JdbcPricingRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Expense expense) {
    jdbc.sql(
            """
            insert into pricing.expense
                (id, cymbal_id, spent_on, purpose, amount, currency, recorded_at)
            values (:id, :cymbal, :spentOn, :purpose, :amount, :currency, :recordedAt)
            """)
        .param("id", expense.id())
        .param("cymbal", expense.cymbalId())
        .param("spentOn", expense.spentOn())
        .param("purpose", expense.purpose())
        .param("amount", expense.amount().amount())
        .param("currency", expense.amount().currency())
        .param("recordedAt", expense.recordedAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public boolean removeExpense(UUID id, Instant now) {
    return jdbc.sql(
                "update pricing.expense set removed_at = :now where id = :id and removed_at is null")
            .param("id", id)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .update()
        > 0;
  }

  @Override
  public List<Expense> expensesOf(UUID cymbalId) {
    return jdbc.sql(
            """
            select * from pricing.expense where cymbal_id = :cymbal and removed_at is null
            order by spent_on, recorded_at
            """)
        .param("cymbal", cymbalId)
        .query((rs, _) ->
            new Expense(
                rs.getObject("id", UUID.class),
                cymbalId,
                rs.getObject("spent_on", LocalDate.class),
                rs.getString("purpose"),
                new Money(rs.getBigDecimal("amount"), rs.getString("currency")),
                rs.getObject("recorded_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  @Override
  public List<MarketRules> rules() {
    Map<Market, MarketRules> known =
        jdbc
            .sql("select * from pricing.market_rules")
            .query((rs, _) ->
                new MarketRules(
                    Market.valueOf(rs.getString("market")),
                    rs.getBigDecimal("fee_percent"),
                    rs.getBigDecimal("shipping"),
                    rs.getBigDecimal("other_costs"),
                    rs.getBigDecimal("minimum_profit"),
                    rs.getBigDecimal("minimum_margin_percent"),
                    rs.getBigDecimal("used_percent")))
            .list()
            .stream()
            .collect(Collectors.toMap(MarketRules::market, Function.identity()));
    return Stream.of(Market.values())
        .map(each -> known.getOrDefault(each, MarketRules.unknown(each)))
        .toList();
  }

  @Override
  public void save(MarketRules rules) {
    jdbc.sql(
            """
            insert into pricing.market_rules
            values (:market, :fee, :shipping, :other, :profit, :margin, :used)
            on conflict (market) do update set
                fee_percent = excluded.fee_percent, shipping = excluded.shipping,
                other_costs = excluded.other_costs, minimum_profit = excluded.minimum_profit,
                minimum_margin_percent = excluded.minimum_margin_percent,
                used_percent = excluded.used_percent
            """)
        .param("market", rules.market().name())
        .param("fee", rules.feePercent())
        .param("shipping", rules.shipping())
        .param("other", rules.otherCosts())
        .param("profit", rules.minimumProfit())
        .param("margin", rules.minimumMarginPercent())
        .param("used", rules.usedPercent())
        .update();
  }
}
