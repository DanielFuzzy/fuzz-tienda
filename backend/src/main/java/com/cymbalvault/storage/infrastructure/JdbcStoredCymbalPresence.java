package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.storage.api.StoredCymbalPresence;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Compartments belong only to the two drawers, so every open stay is one in the cases. */
@Repository
class JdbcStoredCymbalPresence implements StoredCymbalPresence {

  private final JdbcClient jdbc;

  JdbcStoredCymbalPresence(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Set<UUID> inTheCases() {
    return jdbc.sql(
            """
            select p.cymbal_id from storage.placement p
            join storage.compartment c on c.id = p.compartment_id
            where p.ended_at is null
            """)
        .query(UUID.class)
        .set();
  }
}
