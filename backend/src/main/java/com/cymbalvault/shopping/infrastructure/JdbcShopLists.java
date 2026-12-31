package com.cymbalvault.shopping.infrastructure;

import com.cymbalvault.shopping.domain.ShopEntry;
import com.cymbalvault.shopping.domain.ShopList;
import com.cymbalvault.shopping.domain.ShopLists;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcShopLists implements ShopLists {

  private final JdbcClient jdbc;

  JdbcShopLists(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<ShopEntry> of(UUID accountId, ShopList list) {
    return jdbc.sql(
            """
            select cymbal_id, added_at from shopping.entry
            where account_id = :account and list = :list
            order by added_at desc, cymbal_id
            """)
        .param("account", accountId)
        .param("list", list.name())
        .query((rs, _) ->
            new ShopEntry(
                rs.getObject("cymbal_id", UUID.class),
                rs.getObject("added_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  @Override
  public boolean add(UUID accountId, ShopList list, UUID cymbalId, Instant at) {
    // The account's rows are locked first, so that two taps at once can't pass the limit together.
    List<UUID> there =
        jdbc.sql(
                """
                select cymbal_id from shopping.entry
                where account_id = :account and list = :list
                for update
                """)
            .param("account", accountId)
            .param("list", list.name())
            .query(UUID.class)
            .list();
    if (there.contains(cymbalId)) {
      return true;
    }
    if (there.size() >= list.longest()) {
      return false;
    }
    jdbc.sql(
            """
            insert into shopping.entry (account_id, list, cymbal_id, added_at)
            values (:account, :list, :cymbal, :at)
            on conflict do nothing
            """)
        .param("account", accountId)
        .param("list", list.name())
        .param("cymbal", cymbalId)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
    return true;
  }

  @Override
  public void remove(UUID accountId, ShopList list, UUID cymbalId) {
    jdbc.sql(
            """
            delete from shopping.entry
            where account_id = :account and list = :list and cymbal_id = :cymbal
            """)
        .param("account", accountId)
        .param("list", list.name())
        .param("cymbal", cymbalId)
        .update();
  }

  @Override
  public void forget(UUID accountId) {
    jdbc.sql("delete from shopping.entry where account_id = :account")
        .param("account", accountId)
        .update();
  }
}
