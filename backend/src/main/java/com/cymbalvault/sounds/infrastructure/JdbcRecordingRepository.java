package com.cymbalvault.sounds.infrastructure;

import com.cymbalvault.sounds.domain.Flag;
import com.cymbalvault.sounds.domain.Recording;
import com.cymbalvault.sounds.domain.Recording.CaptureMethod;
import com.cymbalvault.sounds.domain.Recording.Facts;
import com.cymbalvault.sounds.domain.Recording.Origin;
import com.cymbalvault.sounds.domain.RecordingRepository;
import com.cymbalvault.sounds.domain.RecordingStatus;
import com.cymbalvault.sounds.domain.Take;
import com.cymbalvault.sounds.domain.Take.Result;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRecordingRepository implements RecordingRepository {

  private final JdbcClient jdbc;

  JdbcRecordingRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(Recording recording) {
    Origin origin = recording.origin();
    boolean added =
        jdbc.sql(
                    """
                    insert into sounds.recording (id, cymbal_id, category_id, media_id, status,
                        capture_method, device_label, microphone, audio_interface, notes,
                        created_at, created_by, version)
                    values (:id, :cymbal, :category, :media, :status, :method, :device, :microphone,
                        :interface, :notes, :createdAt, :createdBy, 0)
                    on conflict (media_id) do nothing
                    """)
                .param("id", recording.id())
                .param("cymbal", recording.cymbalId())
                .param("category", recording.categoryId())
                .param("media", recording.mediaId())
                .param("status", recording.status().name())
                .param("method", origin.method().name())
                .param("device", origin.deviceLabel())
                .param("microphone", origin.microphone())
                .param("interface", origin.audioInterface())
                .param("notes", origin.notes())
                .param("createdAt", at(recording.createdAt()))
                .param("createdBy", recording.createdBy())
                .update()
            == 1;
    if (added) {
      recording.takes().forEach(take -> put(recording, take));
    }
    return added;
  }

  @Override
  public void save(Recording recording) {
    Origin origin = recording.origin();
    Facts facts = recording.facts();
    int changed =
        jdbc.sql(
                """
                update sounds.recording set category_id = :category, status = :status,
                    failure = :failure, microphone = :microphone, audio_interface = :interface,
                    notes = :notes, codec = :codec, sample_rate = :rate, bit_depth = :depth,
                    channels = :channels, seconds = :seconds, decided_at = :decidedAt,
                    decided_by = :decidedBy, approved_take = :approved, version = version + 1
                where id = :id and version = :version
                """)
            .param("category", recording.categoryId())
            .param("status", recording.status().name())
            .param("failure", recording.failure())
            .param("microphone", origin.microphone())
            .param("interface", origin.audioInterface())
            .param("notes", origin.notes())
            .param("codec", facts == null ? null : facts.codec())
            .param("rate", facts == null ? null : facts.sampleRate())
            .param("depth", facts == null ? null : facts.bitDepth())
            .param("channels", facts == null ? null : facts.channels())
            .param("seconds", facts == null ? null : facts.seconds())
            .param("decidedAt", at(recording.decidedAt()))
            .param("decidedBy", recording.decidedBy())
            .param("approved", recording.approvedTake())
            .param("id", recording.id())
            .param("version", recording.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Recording " + recording.id() + " has changed");
    }
    // Earlier ones never change.
    put(recording, recording.latest());
  }

  private void put(Recording recording, Take take) {
    Result result = take.result();
    jdbc.sql(
            """
            insert into sounds.take (id, recording_id, number, created_at, wanted_from, wanted_to,
                from_second, to_second, gain_db, peak_before, peak_after, noise_db, flags, seconds,
                sample_rate, channels, bytes, checksum, peaks, source_peaks, process, settings)
            values (:id, :recording, :number, :createdAt, :wantedFrom, :wantedTo, :from, :to, :gain,
                :before, :after, :noise, :flags, :seconds, :rate, :channels, :bytes, :checksum,
                :peaks, :sourcePeaks, :process, :settings)
            on conflict (id) do update set from_second = excluded.from_second,
                to_second = excluded.to_second, gain_db = excluded.gain_db,
                peak_before = excluded.peak_before, peak_after = excluded.peak_after,
                noise_db = excluded.noise_db, flags = excluded.flags, seconds = excluded.seconds,
                sample_rate = excluded.sample_rate, channels = excluded.channels,
                bytes = excluded.bytes, checksum = excluded.checksum, peaks = excluded.peaks,
                source_peaks = excluded.source_peaks, process = excluded.process,
                settings = excluded.settings
            where take.checksum is null
            """)
        .param("id", take.id())
        .param("recording", recording.id())
        .param("number", take.number())
        .param("createdAt", at(take.createdAt()))
        .param("wantedFrom", take.wantedFrom())
        .param("wantedTo", take.wantedTo())
        .param("from", result == null ? null : result.from())
        .param("to", result == null ? null : result.to())
        .param("gain", result == null ? null : result.gainDb())
        .param("before", result == null ? null : result.peakBefore())
        .param("after", result == null ? null : result.peakAfter())
        .param("noise", result == null ? null : result.noiseDb())
        .param("flags", result == null ? null : joined(result.flags()))
        .param("seconds", result == null ? null : result.seconds())
        .param("rate", result == null ? null : result.sampleRate())
        .param("channels", result == null ? null : result.channels())
        .param("bytes", result == null ? null : result.bytes())
        .param("checksum", result == null ? null : result.checksum())
        .param("peaks", result == null ? null : joined(result.peaks()))
        .param("sourcePeaks", result == null ? null : joined(result.sourcePeaks()))
        .param("process", result == null ? null : result.process())
        .param("settings", result == null ? null : result.settings())
        .update();
  }

  @Override
  public Optional<Recording> find(UUID id) {
    return find("id", id);
  }

  @Override
  public Optional<Recording> findByMedia(UUID mediaId) {
    return find("media_id", mediaId);
  }

  private Optional<Recording> find(String column, UUID value) {
    return jdbc.sql("select * from sounds.recording where " + column + " = :value")
        .param("value", value)
        .query((rs, _) -> recording(rs, takes(List.of(rs.getObject("id", UUID.class)))))
        .optional();
  }

  @Override
  public List<Recording> of(Collection<UUID> cymbalIds) {
    if (cymbalIds.isEmpty()) {
      return List.of();
    }
    List<UUID> ids =
        jdbc.sql("select id from sounds.recording where cymbal_id in (:cymbals)")
            .param("cymbals", cymbalIds)
            .query(UUID.class)
            .list();
    if (ids.isEmpty()) {
      return List.of();
    }
    Map<UUID, List<Take>> takes = takes(ids);
    return jdbc.sql(
            "select * from sounds.recording where id in (:ids) order by created_at desc, id")
        .param("ids", ids)
        .query((rs, _) -> recording(rs, takes))
        .list();
  }

  private Map<UUID, List<Take>> takes(List<UUID> recordingIds) {
    Map<UUID, List<Take>> found = new HashMap<>();
    jdbc.sql("select * from sounds.take where recording_id in (:ids) order by number")
        .param("ids", recordingIds)
        .query(rs -> {
          found
              .computeIfAbsent(rs.getObject("recording_id", UUID.class), _ -> new ArrayList<>())
              .add(take(rs));
        });
    return found;
  }

  private static Recording recording(ResultSet rs, Map<UUID, List<Take>> takes)
      throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    Facts facts =
        rs.getObject("seconds") == null
            ? null
            : new Facts(
                rs.getString("codec"),
                rs.getObject("sample_rate", Integer.class),
                rs.getObject("bit_depth", Integer.class),
                rs.getObject("channels", Integer.class),
                rs.getDouble("seconds"));
    return new Recording(
        id,
        rs.getObject("cymbal_id", UUID.class),
        rs.getObject("category_id", UUID.class),
        rs.getObject("media_id", UUID.class),
        RecordingStatus.valueOf(rs.getString("status")),
        rs.getString("failure"),
        new Origin(
            CaptureMethod.valueOf(rs.getString("capture_method")),
            rs.getString("device_label"),
            rs.getString("microphone"),
            rs.getString("audio_interface"),
            rs.getString("notes")),
        facts,
        instant(rs, "created_at"),
        rs.getString("created_by"),
        instant(rs, "decided_at"),
        rs.getString("decided_by"),
        rs.getObject("approved_take", UUID.class),
        takes.get(id),
        rs.getLong("version"));
  }

  private static Take take(ResultSet rs) throws SQLException {
    Result result =
        rs.getString("checksum") == null
            ? null
            : new Result(
                rs.getDouble("from_second"),
                rs.getDouble("to_second"),
                rs.getDouble("gain_db"),
                rs.getDouble("peak_before"),
                rs.getDouble("peak_after"),
                rs.getObject("noise_db", Double.class),
                flags(rs.getString("flags")),
                rs.getDouble("seconds"),
                rs.getInt("sample_rate"),
                rs.getInt("channels"),
                rs.getLong("bytes"),
                rs.getString("checksum"),
                numbers(rs.getString("peaks")),
                numbers(rs.getString("source_peaks")),
                rs.getInt("process"),
                rs.getString("settings"));
    return new Take(
        rs.getObject("id", UUID.class),
        rs.getInt("number"),
        instant(rs, "created_at"),
        rs.getObject("wanted_from", Double.class),
        rs.getObject("wanted_to", Double.class),
        result);
  }

  private static String joined(Collection<?> values) {
    return values.stream().map(String::valueOf).collect(Collectors.joining(","));
  }

  private static Set<Flag> flags(String text) {
    return text.isEmpty()
        ? Set.of()
        : Arrays.stream(text.split(",")).map(Flag::valueOf).collect(Collectors.toSet());
  }

  private static List<Integer> numbers(String text) {
    return Arrays.stream(text.split(",")).map(Integer::valueOf).toList();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
    return at == null ? null : at.toInstant();
  }
}
