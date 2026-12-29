package com.cymbalvault.media.infrastructure;

import com.cymbalvault.media.api.Certainty;
import com.cymbalvault.media.domain.FileFormat;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaDetails;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.media.domain.Orientation;
import com.cymbalvault.media.domain.Variant;
import com.cymbalvault.media.domain.VariantFacts;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMediaAssetRepository implements MediaAssetRepository {

  private final JdbcClient jdbc;

  JdbcMediaAssetRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(MediaAsset asset) {
    jdbc.sql(
            """
            insert into media.asset
                (id, intake_id, derived_from_id, cymbal_id, acquisition_id, kind, status, file_name,
                size_bytes, format, requested_at, uploaded_at, taken_on, version)
            values (:id, :intake, :derivedFrom, :cymbal, :acquisition, :kind, :status, :fileName,
                :size, :format, :requestedAt, :uploadedAt, :takenOn, 0)
            """)
        .param("id", asset.id())
        .param("intake", asset.intakeId())
        .param("cymbal", asset.cymbalId())
        .param("acquisition", asset.acquisitionId())
        .param("kind", asset.kind().name())
        .param("status", asset.status().name())
        .param("fileName", asset.fileName())
        .param("size", asset.sizeBytes())
        .param("requestedAt", utc(asset.requestedAt()))
        .param("derivedFrom", asset.derivedFromId())
        .param("format", asset.format() == null ? null : asset.format().name())
        .param("uploadedAt", utc(asset.uploadedAt()))
        .param("takenOn", asset.details().takenOn())
        .update();
  }

  @Override
  public void save(MediaAsset asset) {
    MediaDetails details = asset.details();
    int changed =
        jdbc.sql(
                """
                update media.asset set
                    sorted_into = :sortedInto, cymbal_id = :cymbal,
                    acquisition_id = :acquisition,
                    status = :status, format = :format, uploaded_at = :uploadedAt,
                    failure = :failure, caption = :caption, taken_on = :takenOn,
                    microphone = :microphone, distance = :distance, room = :room, codes = :codes,
                    orientation_status = :orientation, turned = :turned,
                    orientation_certainty = :certainty, orientation_method = :method,
                    orientation_in_file = :inFile,
                    technique = :technique, cover_chosen_at = :coverChosenAt,
                    removed_at = :removedAt, version = version + 1
                where id = :id and version = :version
                """)
            .param("status", asset.status().name())
            .param("sortedInto", asset.sortedInto())
            .param("cymbal", asset.cymbalId())
            .param("acquisition", asset.acquisitionId())
            .param("format", asset.format() == null ? null : asset.format().name())
            .param("uploadedAt", utc(asset.uploadedAt()))
            .param("failure", asset.failure())
            .param("caption", details.caption())
            .param("takenOn", details.takenOn())
            .param("microphone", details.microphone())
            .param("distance", details.distance())
            .param("room", details.room())
            .param("technique", details.technique())
            .param("codes", asset.codes() == null ? null : asset.codes().toArray(String[]::new))
            .param("orientation", asset.orientation().status().name())
            .param("turned", asset.orientation().turned())
            .param("certainty", name(asset.orientation().certainty()))
            .param("method", asset.orientation().method())
            .param("inFile", asset.orientation().inFile())
            .param("coverChosenAt", utc(asset.coverChosenAt()))
            .param("removedAt", utc(asset.removedAt()))
            .param("id", asset.id())
            .param("version", asset.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Media asset " + asset.id() + " has changed");
    }
    asset
        .variants()
        .forEach((variant, facts) ->
            jdbc.sql(
                    """
                    insert into media.variant (asset_id, variant, width, height, size_bytes)
                    values (:asset, :variant, :width, :height, :size)
                    on conflict (asset_id, variant) do update set
                        width = excluded.width, height = excluded.height,
                        size_bytes = excluded.size_bytes
                    """)
                .param("asset", asset.id())
                .param("variant", variant.name())
                .param("width", facts.width())
                .param("height", facts.height())
                .param("size", facts.sizeBytes())
                .update());
  }

  @Override
  public Optional<MediaAsset> findById(UUID id) {
    return load("id in (:ids)", List.of(id)).stream().findFirst();
  }

  @Override
  public boolean exists(UUID id) {
    return jdbc.sql("select exists (select 1 from media.asset where id = :id)")
        .param("id", id)
        .query(Boolean.class)
        .single();
  }

  @Override
  public List<MediaAsset> findUploaded(Collection<UUID> cymbalIds) {
    return cymbalIds.isEmpty()
        ? List.of()
        : load("cymbal_id in (:ids) and status <> 'PENDING' and acquisition_id is null", cymbalIds);
  }

  @Override
  public List<MediaAsset> findEvidence(UUID acquisitionId) {
    return load("acquisition_id in (:ids) and status <> 'PENDING'", List.of(acquisitionId));
  }

  @Override
  public List<MediaAsset> findIntakes(Collection<UUID> intakeIds) {
    return load("waits_in in (:ids) and status <> 'PENDING'", intakeIds);
  }

  @Override
  public List<UUID> findIntakesWith(String code) {
    return jdbc.sql(
            """
            select distinct waits_in from media.asset
            where codes @> array[cast(:code as text)] and waits_in is not null
                and removed_at is null and kind <> 'EVIDENCE'
            """)
        .param("code", code)
        .query(UUID.class)
        .list();
  }

  @Override
  public int deletePendingBefore(Instant time) {
    return jdbc.sql("delete from media.asset where status = 'PENDING' and requested_at < :time")
        .param("time", utc(time))
        .update();
  }

  private List<MediaAsset> load(String condition, Collection<UUID> ids) {
    Map<UUID, Map<Variant, VariantFacts>> variants = new HashMap<>();
    jdbc.sql(
            "select v.* from media.variant v join media.asset a on a.id = v.asset_id where a."
                + condition)
        .param("ids", ids)
        .query(rs -> {
          variants
              .computeIfAbsent(
                  rs.getObject("asset_id", UUID.class), _ -> new EnumMap<>(Variant.class))
              .put(
                  Variant.valueOf(rs.getString("variant")),
                  new VariantFacts(
                      rs.getInt("width"), rs.getInt("height"), rs.getLong("size_bytes")));
        });
    return jdbc.sql(
            "select * from media.asset where removed_at is null and "
                + condition
                + " order by uploaded_at, id")
        .param("ids", ids)
        .query((rs, _) -> asset(rs, variants))
        .list();
  }

  private static MediaAsset asset(ResultSet rs, Map<UUID, Map<Variant, VariantFacts>> variants)
      throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    String format = rs.getString("format");
    Array codes = rs.getArray("codes");
    return new MediaAsset(
        id,
        rs.getObject("intake_id", UUID.class),
        rs.getObject("sorted_into", UUID.class),
        rs.getObject("derived_from_id", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        rs.getObject("acquisition_id", UUID.class),
        MediaKind.valueOf(rs.getString("kind")),
        MediaStatus.valueOf(rs.getString("status")),
        rs.getString("file_name"),
        rs.getLong("size_bytes"),
        format == null ? null : FileFormat.valueOf(format),
        instant(rs, "requested_at"),
        instant(rs, "uploaded_at"),
        rs.getString("failure"),
        new MediaDetails(
            rs.getString("caption"),
            rs.getObject("taken_on", LocalDate.class),
            rs.getString("microphone"),
            rs.getString("distance"),
            rs.getString("room"),
            rs.getString("technique")),
        variants.getOrDefault(id, Map.of()),
        codes == null ? null : List.of((String[]) codes.getArray()),
        orientation(rs),
        instant(rs, "cover_chosen_at"),
        instant(rs, "removed_at"),
        rs.getLong("version"));
  }

  private static Orientation orientation(ResultSet rs) throws SQLException {
    String certainty = rs.getString("orientation_certainty");
    return new Orientation(
        Orientation.Status.valueOf(rs.getString("orientation_status")),
        rs.getBoolean("turned"),
        certainty == null ? null : Certainty.valueOf(certainty),
        rs.getObject("orientation_method", Integer.class),
        rs.getObject("orientation_in_file", Integer.class));
  }

  private static String name(Certainty certainty) {
    return certainty == null ? null : certainty.name();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}
