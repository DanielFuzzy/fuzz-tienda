package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.domain.ReceivedEmail;
import com.cymbalvault.aiingestion.domain.ReceivedEmail.Outcome;
import com.cymbalvault.aiingestion.domain.ReceivedEmailRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReceivedEmailRepository implements ReceivedEmailRepository {

  private final JdbcClient jdbc;

  JdbcReceivedEmailRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(ReceivedEmail email) {
    return jdbc.sql(
                """
                insert into aiingestion.received_email (id, provider_id, received_at, outcome)
                values (:id, :provider, :receivedAt, :outcome)
                on conflict (provider_id) do nothing
                """)
            .param("id", email.id())
            .param("provider", email.providerId())
            .param("receivedAt", email.receivedAt().atOffset(ZoneOffset.UTC))
            .param("outcome", email.outcome().name())
            .update()
        == 1;
  }

  @Override
  public void save(ReceivedEmail email) {
    jdbc.sql(
            """
            update aiingestion.received_email set outcome = :outcome, sender = :sender,
                subject = :subject, order_number = :order, left_out = :leftOut
            where id = :id
            """)
        .param("outcome", email.outcome().name())
        .param("sender", email.sender())
        .param("subject", email.subject())
        .param("order", email.orderNumber())
        .param("leftOut", email.leftOut())
        .param("id", email.id())
        .update();
  }

  @Override
  public Optional<ReceivedEmail> findById(UUID id) {
    return jdbc.sql("select * from aiingestion.received_email where id = :id")
        .param("id", id)
        .query((rs, _) -> email(rs))
        .optional();
  }

  @Override
  public List<ReceivedEmail> findByOrder(String orderNumber) {
    return jdbc.sql(
            """
            select * from aiingestion.received_email
            where order_number = :order and outcome = 'DRAFTED' order by received_at, id
            """)
        .param("order", orderNumber)
        .query((rs, _) -> email(rs))
        .list();
  }

  @Override
  public List<ReceivedEmail> findIgnored(Instant since, int limit) {
    return jdbc.sql(
            """
            select * from aiingestion.received_email
            where received_at >= :since and outcome not in ('WAITING', 'DRAFTED')
            order by received_at desc, id limit :limit
            """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .param("limit", limit)
        .query((rs, _) -> email(rs))
        .list();
  }

  private static ReceivedEmail email(ResultSet rs) throws SQLException {
    return new ReceivedEmail(
        rs.getObject("id", UUID.class),
        rs.getString("provider_id"),
        rs.getObject("received_at", OffsetDateTime.class).toInstant(),
        Outcome.valueOf(rs.getString("outcome")),
        rs.getString("sender"),
        rs.getString("subject"),
        rs.getString("order_number"),
        rs.getInt("left_out"));
  }
}
