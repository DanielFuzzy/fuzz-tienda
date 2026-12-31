package com.cymbalvault.marketwatch.infrastructure;

import com.cymbalvault.marketwatch.domain.UsageRepository;
import java.time.LocalDate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcUsageRepository implements UsageRepository {

  private final JdbcClient jdbc;

  JdbcUsageRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(String provider, LocalDate day, int calls) {
    jdbc.sql(
            """
            insert into marketwatch.usage (provider, day, calls) values (:provider, :day, :calls)
            on conflict (provider, day) do update set calls = usage.calls + excluded.calls
            """)
        .param("provider", provider)
        .param("day", day)
        .param("calls", calls)
        .update();
  }

  @Override
  public int calls(String provider, LocalDate day) {
    return jdbc.sql("select calls from marketwatch.usage where provider = :provider and day = :day")
        .param("provider", provider)
        .param("day", day)
        .query(Integer.class)
        .optional()
        .orElse(0);
  }
}
