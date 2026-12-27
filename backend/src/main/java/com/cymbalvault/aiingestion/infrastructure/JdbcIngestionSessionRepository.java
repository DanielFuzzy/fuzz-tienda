package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.IngestionSession;
import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.Proposal;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.aiingestion.domain.Review;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIngestionSessionRepository implements IngestionSessionRepository {

  private final JdbcClient jdbc;

  JdbcIngestionSessionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(IngestionSession session) {
    jdbc.sql(
            """
            insert into aiingestion.session
                (id, status, source_text, language, created_at, version)
            values (:id, :status, :text, :language, :createdAt, 0)
            """)
        .param("id", session.id())
        .param("status", session.status().name())
        .param("text", session.sourceText())
        .param("language", session.language().name())
        .param("createdAt", session.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void save(IngestionSession session) {
    int changed =
        jdbc.sql(
                """
                update aiingestion.session set
                    status = :status, source_text = :text, note = :note, language = :language, failure = :failure,
                    analyzed_by = :analyzedBy, cymbal_id = :cymbal, version = version + 1,
                    form = case when :finished then null else form end
                where id = :id and version = :version
                """)
            .param("status", session.status().name())
            .param("text", session.sourceText())
            .param("note", session.note())
            .param("language", session.language().name())
            .param("failure", session.failure())
            .param("analyzedBy", session.analyzedBy())
            .param("cymbal", session.cymbalId())
            .param("finished", session.isFinished())
            .param("id", session.id())
            .param("version", session.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Ingestion " + session.id() + " has changed");
    }
    jdbc.sql("delete from aiingestion.proposal where session_id = :id")
        .param("id", session.id())
        .update();
    int position = 0;
    for (Proposal proposal : session.proposals()) {
      jdbc.sql(
              """
              insert into aiingestion.proposal
                  (id, session_id, position, field, value, confidence, media_id, evidence, review,
                   confirmed_value)
              values (:id, :session, :position, :field, :value, :confidence, :media, :evidence,
                      :review, :confirmed)
              """)
          .param("id", proposal.id())
          .param("session", session.id())
          .param("position", position++)
          .param("field", proposal.field().name())
          .param("value", proposal.value())
          .param("confidence", proposal.confidence().name())
          .param("media", proposal.mediaId())
          .param("evidence", proposal.evidence())
          .param("review", proposal.review().name())
          .param("confirmed", proposal.confirmedValue())
          .update();
    }
  }

  @Override
  public Optional<IngestionSession> findById(UUID id) {
    return jdbc.sql("select * from aiingestion.session where id = :id")
        .param("id", id)
        .query((rs, _) -> session(rs))
        .optional();
  }

  @Override
  public String findForm(UUID id) {
    return jdbc.sql("select coalesce(form, '') from aiingestion.session where id = :id")
        .param("id", id)
        .query(String.class)
        .optional()
        .filter(form -> !form.isEmpty())
        .orElse(null);
  }

  @Override
  public void saveForm(UUID id, String form) {
    jdbc.sql(
            """
            update aiingestion.session set form = :form
            where id = :id and status not in ('CONFIRMED', 'DISCARDED')
            """)
        .param("form", form)
        .param("id", id)
        .update();
  }

  @Override
  public Optional<OwnerLanguage> findLastLanguage() {
    return jdbc.sql(
            """
            select language from aiingestion.session where analyzed_by is not null
            order by created_at desc limit 1
            """)
        .query(String.class)
        .optional()
        .map(OwnerLanguage::valueOf);
  }

  @Override
  public List<IngestionSession> findUnfinished() {
    return jdbc.sql(
            """
            select * from aiingestion.session s where status not in ('CONFIRMED', 'DISCARDED')
              and not exists (select 1 from aiingestion.batch_draft b where b.draft_id = s.id)
            order by created_at desc
            """)
        .query((rs, _) -> session(rs))
        .list();
  }

  private IngestionSession session(ResultSet rs) throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    return new IngestionSession(
        id,
        SessionStatus.valueOf(rs.getString("status")),
        rs.getString("source_text"),
        rs.getString("note"),
        OwnerLanguage.valueOf(rs.getString("language")),
        rs.getString("failure"),
        rs.getString("analyzed_by"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getObject("cymbal_id", UUID.class),
        proposals(id),
        rs.getLong("version"));
  }

  private List<Proposal> proposals(UUID sessionId) {
    return jdbc.sql("select * from aiingestion.proposal where session_id = :id order by position")
        .param("id", sessionId)
        .query((rs, _) ->
            new Proposal(
                rs.getObject("id", UUID.class),
                ProposedField.valueOf(rs.getString("field")),
                rs.getString("value"),
                Confidence.valueOf(rs.getString("confidence")),
                rs.getObject("media_id", UUID.class),
                rs.getString("evidence"),
                Review.valueOf(rs.getString("review")),
                rs.getString("confirmed_value")))
        .list();
  }
}
