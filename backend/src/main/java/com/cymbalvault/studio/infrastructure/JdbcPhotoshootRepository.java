package com.cymbalvault.studio.infrastructure;

import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Photoshoot;
import com.cymbalvault.studio.domain.PhotoshootRepository;
import com.cymbalvault.studio.domain.Pose;
import com.cymbalvault.studio.domain.ShootStatus;
import com.cymbalvault.studio.domain.ShootStyle;
import com.cymbalvault.studio.domain.Shot;
import com.cymbalvault.studio.domain.Shot.Box;
import com.cymbalvault.studio.domain.Shot.Made;
import com.cymbalvault.studio.domain.Shot.Scenery;
import com.cymbalvault.studio.domain.ShotRole;
import com.cymbalvault.studio.domain.ShotStatus;
import com.cymbalvault.studio.domain.Sight;
import com.cymbalvault.studio.domain.Stand;
import com.cymbalvault.studio.domain.Warmth;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPhotoshootRepository implements PhotoshootRepository {

  private final JdbcClient jdbc;

  JdbcPhotoshootRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Photoshoot shoot) {
    jdbc.sql(
            """
            insert into studio.shoot
                (id, cymbal_id, style, scene_id, stand, status, created_at, created_by, version)
            values (:id, :cymbal, :style, :scene, :stand, :status, :createdAt, :createdBy, 0)
            """)
        .param("id", shoot.id())
        .param("cymbal", shoot.cymbalId())
        .param("style", shoot.style().name())
        .param("scene", shoot.sceneId())
        .param("stand", shoot.stand().name())
        .param("status", shoot.status().name())
        .param("createdAt", at(shoot.createdAt()))
        .param("createdBy", shoot.createdBy())
        .update();
    shoot.shots().forEach(shot -> put(shoot, shot));
  }

  @Override
  public void save(Photoshoot shoot) {
    int changed =
        jdbc.sql(
                """
                update studio.shoot set scene_id = :scene, stand = :stand, status = :status,
                    failure = :failure, approved_at = :approvedAt, approved_by = :approvedBy,
                    version = version + 1
                where id = :id and version = :version
                """)
            .param("scene", shoot.sceneId())
            .param("stand", shoot.stand().name())
            .param("status", shoot.status().name())
            .param("failure", shoot.failure())
            .param("approvedAt", at(shoot.approvedAt()))
            .param("approvedBy", shoot.approvedBy())
            .param("id", shoot.id())
            .param("version", shoot.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Photoshoot " + shoot.id() + " has changed");
    }
    // Those that go first, because only one for each role may be on show.
    shoot.shots().stream()
        .sorted(Comparator.comparing(Shot::published))
        .forEach(shot -> put(shoot, shot));
  }

  private void put(Photoshoot shoot, Shot shot) {
    Made made = shot.made();
    Box box = made == null ? null : made.box();
    Scenery scenery = made == null ? null : made.scenery();
    Pose pose = scenery == null ? null : scenery.sight().pose();
    jdbc.sql(
            """
            insert into studio.shot (id, shoot_id, cymbal_id, role, number, photo_id, status,
                failure, created_at, decided_at, decided_by, published, width, height, bytes,
                checksum, source_checksum, stand, box_x, box_y, box_width, box_height, process,
                mask_checksum, roundness, towards, off_x, off_y, hole_found, light, warmth,
                hole_x, hole_y, rim_x, rim_y, rim_diameter, room_turned, stand_version)
            values (:id, :shoot, :cymbal, :role, :number, :photo, :status, :failure, :createdAt,
                :decidedAt, :decidedBy, :published, :width, :height, :bytes, :checksum,
                :sourceChecksum, :stand, :boxX, :boxY, :boxWidth, :boxHeight, :process,
                :maskChecksum, :roundness, :towards, :offX, :offY, :holeFound, :light, :warmth,
                :holeX, :holeY, :rimX, :rimY, :rimDiameter, :roomTurned, :standVersion)
            on conflict (id) do update set photo_id = excluded.photo_id, status = excluded.status,
                failure = excluded.failure, decided_at = excluded.decided_at,
                decided_by = excluded.decided_by, published = excluded.published,
                width = excluded.width, height = excluded.height, bytes = excluded.bytes,
                checksum = excluded.checksum, source_checksum = excluded.source_checksum,
                stand = excluded.stand, box_x = excluded.box_x, box_y = excluded.box_y,
                box_width = excluded.box_width, box_height = excluded.box_height,
                process = excluded.process,
                mask_checksum = excluded.mask_checksum,
                roundness = excluded.roundness,
                towards = excluded.towards,
                off_x = excluded.off_x,
                off_y = excluded.off_y,
                hole_found = excluded.hole_found,
                light = excluded.light,
                warmth = excluded.warmth,
                hole_x = excluded.hole_x,
                hole_y = excluded.hole_y,
                rim_x = excluded.rim_x,
                rim_y = excluded.rim_y,
                rim_diameter = excluded.rim_diameter,
                room_turned = excluded.room_turned,
                stand_version = excluded.stand_version
            """)
        .param("id", shot.id())
        .param("shoot", shoot.id())
        .param("cymbal", shoot.cymbalId())
        .param("role", shot.role().name())
        .param("number", shot.number())
        .param("photo", shot.photoId())
        .param("status", shot.status().name())
        .param("failure", shot.failure())
        .param("createdAt", at(shot.createdAt()))
        .param("decidedAt", at(shot.decidedAt()))
        .param("decidedBy", shot.decidedBy())
        .param("published", shot.published())
        .param("width", made == null ? null : made.width())
        .param("height", made == null ? null : made.height())
        .param("bytes", made == null ? null : made.bytes())
        .param("checksum", made == null ? null : made.checksum())
        .param("sourceChecksum", made == null ? null : made.sourceChecksum())
        .param("stand", made == null ? null : made.stand().name())
        .param("boxX", box == null ? null : box.x())
        .param("boxY", box == null ? null : box.y())
        .param("boxWidth", box == null ? null : box.width())
        .param("boxHeight", box == null ? null : box.height())
        .param("process", made == null ? null : made.process())
        .param("maskChecksum", made == null ? null : made.maskChecksum())
        .param("roundness", pose == null ? null : pose.roundness())
        .param("towards", pose == null ? null : pose.towards())
        .param("offX", pose == null ? null : pose.holeX())
        .param("offY", pose == null ? null : pose.holeY())
        .param("holeFound", pose == null ? null : pose.holeFound())
        .param("light", scenery == null ? null : scenery.sight().light().name())
        .param("warmth", scenery == null ? null : scenery.sight().warmth().name())
        .param("holeX", scenery == null ? null : scenery.holeX())
        .param("holeY", scenery == null ? null : scenery.holeY())
        .param("rimX", scenery == null ? null : scenery.rimX())
        .param("rimY", scenery == null ? null : scenery.rimY())
        .param("rimDiameter", scenery == null ? null : scenery.rimDiameter())
        .param("roomTurned", scenery == null ? null : scenery.roomTurned())
        .param("standVersion", scenery == null ? null : scenery.standVersion())
        .update();
  }

  @Override
  public void hideOthers(Photoshoot shoot) {
    // Raising the version keeps a page that was opened before from deciding on old facts.
    jdbc.sql(
            """
            update studio.shoot set version = version + 1
            where cymbal_id = :cymbal and id <> :id
              and exists (select from studio.shot
                          where shot.shoot_id = shoot.id and shot.published)
            """)
        .param("cymbal", shoot.cymbalId())
        .param("id", shoot.id())
        .update();
    jdbc.sql(
            """
            update studio.shot set published = false
            where cymbal_id = :cymbal and shoot_id <> :id and published
            """)
        .param("cymbal", shoot.cymbalId())
        .param("id", shoot.id())
        .update();
  }

  @Override
  public Optional<Photoshoot> find(UUID id) {
    return jdbc.sql("select * from studio.shoot where id = :id")
        .param("id", id)
        .query((rs, _) -> shoot(rs))
        .optional();
  }

  @Override
  public Optional<Photoshoot> findByShot(UUID shotId) {
    return jdbc.sql("select shoot_id from studio.shot where id = :id")
        .param("id", shotId)
        .query(UUID.class)
        .optional()
        .flatMap(this::find);
  }

  @Override
  public List<Photoshoot> ofCymbal(UUID cymbalId) {
    return jdbc.sql(
            "select * from studio.shoot where cymbal_id = :cymbal order by created_at desc, id")
        .param("cymbal", cymbalId)
        .query((rs, _) -> shoot(rs))
        .list();
  }

  @Override
  public List<PublishedShot> published(Collection<UUID> cymbalIds) {
    if (cymbalIds.isEmpty()) {
      return List.of();
    }
    return jdbc
        .sql("select * from studio.shot where cymbal_id in (:cymbals) and published")
        .param("cymbals", cymbalIds)
        .query((rs, _) ->
            new PublishedShot(
                rs.getObject("cymbal_id", UUID.class),
                rs.getObject("photo_id", UUID.class),
                shot(rs)))
        .list()
        .stream()
        .sorted(Comparator.comparing(each -> each.shot().role()))
        .toList();
  }

  private Photoshoot shoot(ResultSet rs) throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    List<Shot> shots =
        jdbc
            .sql("select * from studio.shot where shoot_id = :id")
            .param("id", id)
            .query((row, _) -> shot(row))
            .list()
            .stream()
            .sorted(Comparator.comparing(Shot::role).thenComparing(Shot::number))
            .toList();
    return new Photoshoot(
        id,
        rs.getObject("cymbal_id", UUID.class),
        ShootStyle.valueOf(rs.getString("style")),
        rs.getObject("scene_id", UUID.class),
        Stand.valueOf(rs.getString("stand")),
        ShootStatus.valueOf(rs.getString("status")),
        rs.getString("failure"),
        instant(rs, "created_at"),
        rs.getString("created_by"),
        instant(rs, "approved_at"),
        rs.getString("approved_by"),
        shots,
        rs.getLong("version"));
  }

  private static Shot shot(ResultSet rs) throws SQLException {
    Box box =
        rs.getObject("box_x") == null
            ? null
            : new Box(
                rs.getDouble("box_x"),
                rs.getDouble("box_y"),
                rs.getDouble("box_width"),
                rs.getDouble("box_height"));
    Made made =
        rs.getString("checksum") == null
            ? null
            : new Made(
                rs.getInt("width"),
                rs.getInt("height"),
                rs.getLong("bytes"),
                rs.getString("checksum"),
                rs.getString("source_checksum"),
                Stand.valueOf(rs.getString("stand")),
                box,
                rs.getInt("process"),
                rs.getString("mask_checksum"),
                scenery(rs));
    return new Shot(
        rs.getObject("id", UUID.class),
        ShotRole.valueOf(rs.getString("role")),
        rs.getInt("number"),
        rs.getObject("photo_id", UUID.class),
        ShotStatus.valueOf(rs.getString("status")),
        rs.getString("failure"),
        made,
        instant(rs, "created_at"),
        instant(rs, "decided_at"),
        rs.getString("decided_by"),
        rs.getBoolean("published"));
  }

  private static Scenery scenery(ResultSet rs) throws SQLException {
    if (rs.getObject("roundness") == null) {
      return null;
    }
    return new Scenery(
        new Sight(
            new Pose(
                rs.getDouble("roundness"),
                rs.getDouble("towards"),
                rs.getDouble("off_x"),
                rs.getDouble("off_y"),
                rs.getBoolean("hole_found")),
            Light.valueOf(rs.getString("light")),
            Warmth.valueOf(rs.getString("warmth"))),
        rs.getDouble("hole_x"),
        rs.getDouble("hole_y"),
        rs.getDouble("rim_x"),
        rs.getDouble("rim_y"),
        rs.getDouble("rim_diameter"),
        rs.getBoolean("room_turned"),
        rs.getObject("stand_version", Integer.class));
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
    return at == null ? null : at.toInstant();
  }
}
