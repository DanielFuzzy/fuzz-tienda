package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Measurements;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhoto.Result;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import com.cymbalvault.studio.domain.StudioStatus;
import com.cymbalvault.studio.domain.StudioView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcStudioPhotoRepository implements StudioPhotoRepository {

  private final JdbcClient jdbc;

  JdbcStudioPhotoRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(StudioPhoto photo) {
    return jdbc.sql(
                """
                insert into studio.photo (id, cymbal_id, source_id, created_at, status, version)
                values (:id, :cymbal, :source, :createdAt, :status, 0)
                on conflict (source_id) where status <> 'REJECTED' do nothing
                """)
            .param("id", photo.id())
            .param("cymbal", photo.cymbalId())
            .param("source", photo.sourceId())
            .param("createdAt", photo.createdAt().atOffset(ZoneOffset.UTC))
            .param("status", photo.status().name())
            .update()
        == 1;
  }

  @Override
  public void save(StudioPhoto photo) {
    Measurements measured = photo.measurements();
    Result result = photo.result();
    int changed =
        jdbc.sql(
                """
                update studio.photo set
                    status = :status, view = :view, failure = :failure,
                    width = :width, height = :height, subject_share = :subjectShare,
                    rim_in_sight = :rimInSight, roundness = :roundness, hole_found = :holeFound,
                    edge_width = :edgeWidth, fingerprint = :fingerprint,
                    result_id = :result, background_id = :background, logo_id = :logo, version = version + 1
                where id = :id and version = :version
                """)
            .param("status", photo.status().name())
            .param("view", photo.view() == null ? null : photo.view().name())
            .param("failure", photo.failure())
            .param("width", measured == null ? null : measured.width())
            .param("height", measured == null ? null : measured.height())
            .param("subjectShare", measured == null ? null : measured.subjectShare())
            .param("rimInSight", measured == null ? null : measured.rimInSight())
            .param("roundness", measured == null ? null : measured.roundness())
            .param("holeFound", measured == null ? null : measured.holeFound())
            .param("edgeWidth", measured == null ? null : measured.edgeWidth())
            .param("fingerprint", measured == null ? null : measured.fingerprint())
            .param("result", result == null ? null : result.id())
            .param("background", result == null ? null : result.backgroundId())
            .param("logo", result == null ? null : result.logoId().orElse(null))
            .param("id", photo.id())
            .param("version", photo.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Studio photo " + photo.id() + " has changed");
    }
  }

  @Override
  public Optional<StudioPhoto> findById(UUID id) {
    return jdbc.sql("select * from studio.photo where id = :id")
        .param("id", id)
        .query((rs, _) -> photo(rs))
        .optional();
  }

  @Override
  public List<StudioPhoto> findCurrent(UUID cymbalId) {
    return jdbc.sql(
            """
            select * from studio.photo where cymbal_id = :cymbal and status <> 'REJECTED'
            order by created_at, id
            """)
        .param("cymbal", cymbalId)
        .query((rs, _) -> photo(rs))
        .list();
  }

  @Override
  public void faceMade(UUID photoId, Instant at) {
    jdbc.sql("update studio.photo set face_at = :at where id = :id")
        .param("at", at.atOffset(ZoneOffset.UTC))
        .param("id", photoId)
        .update();
  }

  @Override
  public List<StudioPhoto> findWithFace(Collection<UUID> cymbalIds) {
    if (cymbalIds.isEmpty()) {
      return List.of();
    }
    return jdbc
        .sql(
            """
            select * from studio.photo where cymbal_id in (:cymbals) and face_at is not null
            order by created_at desc, id
            """)
        .param("cymbals", cymbalIds)
        .query((rs, _) -> photo(rs))
        .list()
        .stream()
        .filter(StudioPhoto::showsASide)
        .toList();
  }

  private static StudioPhoto photo(ResultSet rs) throws SQLException {
    String view = rs.getString("view");
    UUID resultId = rs.getObject("result_id", UUID.class);
    Measurements measured =
        rs.getObject("width") == null
            ? null
            : new Measurements(
                rs.getInt("width"),
                rs.getInt("height"),
                rs.getDouble("subject_share"),
                rs.getObject("rim_in_sight", Double.class),
                rs.getObject("roundness", Double.class),
                rs.getBoolean("hole_found"),
                rs.getDouble("edge_width"),
                rs.getLong("fingerprint"));
    return new StudioPhoto(
        rs.getObject("id", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        rs.getObject("source_id", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        StudioStatus.valueOf(rs.getString("status")),
        view == null ? null : StudioView.valueOf(view),
        measured,
        rs.getString("failure"),
        resultId == null
            ? null
            : new Result(
                resultId,
                rs.getObject("background_id", UUID.class),
                Optional.ofNullable(rs.getObject("logo_id", UUID.class))),
        rs.getLong("version"));
  }
}
