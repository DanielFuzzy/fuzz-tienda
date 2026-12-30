package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Composition;
import com.cymbalvault.studio.domain.Composition.Layout;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Measurements;
import com.cymbalvault.studio.domain.Measurements.Extent;
import com.cymbalvault.studio.domain.Pose;
import com.cymbalvault.studio.domain.Profile;
import com.cymbalvault.studio.domain.Sight;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import com.cymbalvault.studio.domain.StudioStatus;
import com.cymbalvault.studio.domain.StudioView;
import com.cymbalvault.studio.domain.Warmth;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
                insert into studio.photo (id, cymbal_id, source_id, created_at, status, profile, automatic, version)
                values (:id, :cymbal, :source, :createdAt, :status, :profile, :automatic, 0)
                on conflict (source_id) where status <> 'REJECTED' do nothing
                """)
            .param("id", photo.id())
            .param("cymbal", photo.cymbalId())
            .param("source", photo.sourceId())
            .param("createdAt", photo.createdAt().atOffset(ZoneOffset.UTC))
            .param("status", photo.status().name())
            .param("profile", photo.profile().name())
            .param("automatic", photo.automatic())
            .update()
        == 1;
  }

  @Override
  public void save(StudioPhoto photo) {
    Measurements measured = photo.measurements();
    Extent extent = measured == null ? null : measured.extent();
    int changed =
        jdbc.sql(
                """
                update studio.photo set
                    status = :status, profile = :profile, automatic = :automatic, view = :view, failure = :failure,
                    width = :width, height = :height, subject_share = :subjectShare,
                    rim_in_sight = :rimInSight, roundness = :roundness, hole_found = :holeFound,
                    edge_width = :edgeWidth, fingerprint = :fingerprint,
                    rim_diameter = :rimDiameter, subject_width = :subjectWidth,
                    subject_height = :subjectHeight, brightness = :brightness,
                    size_ratio = :sizeRatio, left_out = :leftOut, result_id = :result, version = version + 1
                where id = :id and version = :version
                """)
            .param("status", photo.status().name())
            .param("profile", photo.profile().name())
            .param("automatic", photo.automatic())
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
            .param("rimDiameter", extent == null ? null : extent.rimDiameter())
            .param("subjectWidth", extent == null ? null : extent.width())
            .param("subjectHeight", extent == null ? null : extent.height())
            .param("brightness", extent == null ? null : extent.brightness())
            .param("sizeRatio", extent == null ? null : extent.sizeRatio())
            .param("leftOut", extent == null ? null : extent.leftOut())
            .param("result", photo.resultId())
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
  public boolean known(UUID sourceId) {
    return jdbc.sql("select exists (select from studio.photo where source_id = :source)")
        .param("source", sourceId)
        .query(Boolean.class)
        .single();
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
  public void add(Composition composition) {
    Layout layout = composition.layout();
    jdbc.sql(
            """
            insert into studio.composition
                (id, photo_id, background_id, logo_id, x, y, size, rotation, crop_left, crop_top,
                 crop_side, light, seed, true_to_size, created_at)
            values (:id, :photo, :background, :logo, :x, :y, :size, :rotation, :cropLeft, :cropTop,
                    :cropSide, :light, :seed, :trueToSize, :createdAt)
            """)
        .param("id", composition.id())
        .param("photo", composition.photoId())
        .param("background", composition.backgroundId())
        .param("logo", composition.logoId().orElse(null))
        .param("x", layout.x())
        .param("y", layout.y())
        .param("size", layout.size())
        .param("rotation", layout.rotation())
        .param("cropLeft", layout.cropLeft())
        .param("cropTop", layout.cropTop())
        .param("cropSide", layout.cropSide())
        .param("light", layout.light().name())
        .param("seed", composition.seed())
        .param("trueToSize", composition.trueToSize())
        .param("createdAt", composition.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public Optional<Composition> findComposition(UUID id) {
    return jdbc.sql("select * from studio.composition where id = :id")
        .param("id", id)
        .query((rs, _) -> composition(rs))
        .optional();
  }

  @Override
  public void finished(UUID compositionId) {
    jdbc.sql("update studio.composition set finished = true where id = :id")
        .param("id", compositionId)
        .update();
  }

  @Override
  public List<Composition> findCompositions(UUID cymbalId) {
    return jdbc.sql(
            """
            select c.* from studio.composition c join studio.photo p on p.id = c.photo_id
            where p.cymbal_id = :cymbal and c.finished order by c.number desc
            """)
        .param("cymbal", cymbalId)
        .query((rs, _) -> composition(rs))
        .list();
  }

  private static Composition composition(ResultSet rs) throws SQLException {
    return new Composition(
        rs.getObject("id", UUID.class),
        rs.getObject("photo_id", UUID.class),
        rs.getObject("background_id", UUID.class),
        Optional.ofNullable(rs.getObject("logo_id", UUID.class)),
        new Layout(
            rs.getDouble("x"),
            rs.getDouble("y"),
            rs.getDouble("size"),
            rs.getDouble("rotation"),
            rs.getDouble("crop_left"),
            rs.getDouble("crop_top"),
            rs.getDouble("crop_side"),
            Light.valueOf(rs.getString("light"))),
        rs.getLong("seed"),
        rs.getBoolean("true_to_size"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }

  @Override
  public void faceMade(UUID photoId, Instant at) {
    jdbc.sql("update studio.photo set face_at = :at where id = :id")
        .param("at", at.atOffset(ZoneOffset.UTC))
        .param("id", photoId)
        .update();
  }

  @Override
  public void keepSight(UUID photoId, Sight sight, Instant at) {
    jdbc.sql(
            """
            insert into studio.sight (photo_id, roundness, towards, hole_x, hole_y, hole_found,
                light, warmth, measured_at)
            values (:photo, :roundness, :towards, :holeX, :holeY, :holeFound, :light, :warmth, :at)
            on conflict (photo_id) do update set roundness = excluded.roundness,
                towards = excluded.towards, hole_x = excluded.hole_x, hole_y = excluded.hole_y,
                hole_found = excluded.hole_found, light = excluded.light,
                warmth = excluded.warmth, measured_at = excluded.measured_at
            """)
        .param("photo", photoId)
        .param("roundness", sight.pose().roundness())
        .param("towards", sight.pose().towards())
        .param("holeX", sight.pose().holeX())
        .param("holeY", sight.pose().holeY())
        .param("holeFound", sight.pose().holeFound())
        .param("light", sight.light().name())
        .param("warmth", sight.warmth().name())
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public Map<UUID, Sight> sights(Collection<UUID> photoIds) {
    Map<UUID, Sight> found = new HashMap<>();
    if (!photoIds.isEmpty()) {
      jdbc.sql("select * from studio.sight where photo_id in (:photos)")
          .param("photos", photoIds)
          .query(rs -> {
            found.put(
                rs.getObject("photo_id", UUID.class),
                new Sight(
                    new Pose(
                        rs.getDouble("roundness"),
                        rs.getDouble("towards"),
                        rs.getDouble("hole_x"),
                        rs.getDouble("hole_y"),
                        rs.getBoolean("hole_found")),
                    Light.valueOf(rs.getString("light")),
                    Warmth.valueOf(rs.getString("warmth"))));
          });
    }
    return found;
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
    Extent extent =
        rs.getObject("subject_width") == null
            ? null
            : new Extent(
                rs.getObject("rim_diameter", Double.class),
                rs.getInt("subject_width"),
                rs.getInt("subject_height"),
                rs.getObject("brightness", Double.class),
                rs.getObject("size_ratio", Double.class),
                rs.getObject("left_out", Double.class));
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
                rs.getLong("fingerprint"),
                extent);
    return new StudioPhoto(
        rs.getObject("id", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        rs.getObject("source_id", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getBoolean("automatic"),
        StudioStatus.valueOf(rs.getString("status")),
        Profile.valueOf(rs.getString("profile")),
        view == null ? null : StudioView.valueOf(view),
        measured,
        rs.getString("failure"),
        rs.getObject("result_id", UUID.class),
        rs.getLong("version"));
  }
}
