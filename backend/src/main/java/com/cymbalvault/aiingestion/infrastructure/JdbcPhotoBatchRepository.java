package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.domain.BatchStatus;
import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.PhotoBatch;
import com.cymbalvault.aiingestion.domain.PhotoBatchRepository;
import com.cymbalvault.aiingestion.domain.PhotoGroup;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPhotoBatchRepository implements PhotoBatchRepository {

  private final JdbcClient jdbc;

  JdbcPhotoBatchRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(PhotoBatch batch) {
    jdbc.sql(
            """
            insert into aiingestion.batch (id, status, language, created_at, version)
            values (:id, :status, :language, :createdAt, 0)
            """)
        .param("id", batch.id())
        .param("status", batch.status().name())
        .param("language", batch.language().name())
        .param("createdAt", batch.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void save(PhotoBatch batch) {
    int changed =
        jdbc.sql(
                """
                update aiingestion.batch set status = :status, automatic = :automatic, language = :language, note = :note,
                  failure = :failure, grouped_by = :groupedBy, version = version + 1
                where id = :id and version = :version
                """)
            .param("status", batch.status().name())
            .param("automatic", batch.isAutomatic())
            .param("language", batch.language().name())
            .param("note", batch.note())
            .param("failure", batch.failure())
            .param("groupedBy", batch.groupedBy())
            .param("id", batch.id())
            .param("version", batch.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Batch " + batch.id() + " has changed");
    }
    jdbc.sql("delete from aiingestion.photo_group where batch_id = :id")
        .param("id", batch.id())
        .update();
    int position = 0;
    for (PhotoGroup group : batch.groups()) {
      jdbc.sql(
              """
              insert into aiingestion.photo_group
                  (id, batch_id, position, photos, confidence, evidence)
              values (:id, :batch, :position, cast(string_to_array(:photos, ',') as uuid[]),
                  :confidence, :evidence)
              """)
          .param("id", group.id())
          .param("batch", batch.id())
          .param("position", position++)
          .param(
              "photos",
              group.photos().stream().map(UUID::toString).collect(Collectors.joining(",")))
          .param("confidence", group.confidence() == null ? null : group.confidence().name())
          .param("evidence", group.evidence())
          .update();
    }
  }

  @Override
  public Optional<PhotoBatch> findById(UUID id) {
    return jdbc.sql("select * from aiingestion.batch where id = :id")
        .param("id", id)
        .query((rs, _) -> batch(rs))
        .optional();
  }

  @Override
  public List<PhotoBatch> findUnfinished() {
    return jdbc.sql(
            """
            select * from aiingestion.batch where status not in ('FINISHED', 'DISCARDED')
            order by created_at desc
            """)
        .query((rs, _) -> batch(rs))
        .list();
  }

  private PhotoBatch batch(ResultSet rs) throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    return new PhotoBatch(
        id,
        BatchStatus.valueOf(rs.getString("status")),
        rs.getBoolean("automatic"),
        OwnerLanguage.valueOf(rs.getString("language")),
        rs.getString("note"),
        rs.getString("failure"),
        rs.getString("grouped_by"),
        groups(id),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getLong("version"));
  }

  private List<PhotoGroup> groups(UUID batchId) {
    return jdbc.sql("select * from aiingestion.photo_group where batch_id = :id order by position")
        .param("id", batchId)
        .query((rs, _) -> {
          String confidence = rs.getString("confidence");
          return new PhotoGroup(
              rs.getObject("id", UUID.class),
              List.of((UUID[]) rs.getArray("photos").getArray()),
              confidence == null ? null : Confidence.valueOf(confidence),
              rs.getString("evidence"));
        })
        .list();
  }
}
