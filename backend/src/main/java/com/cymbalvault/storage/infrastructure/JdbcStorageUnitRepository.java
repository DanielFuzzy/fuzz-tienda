package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.storage.domain.Stack;
import com.cymbalvault.storage.domain.StackSettings;
import com.cymbalvault.storage.domain.StorageUnit;
import com.cymbalvault.storage.domain.StorageUnitRepository;
import com.cymbalvault.storage.domain.UnitDetails;
import com.cymbalvault.storage.domain.UnitKind;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Stores the whole unit with plain SQL. Every save raises the version of the unit row, also when
 * only its contents changed, which is what makes concurrent moves safe (ADR 0007).
 */
@Repository
class JdbcStorageUnitRepository implements StorageUnitRepository {

  private record StackRow(UUID id, UUID unitId, StackSettings settings) {}

  private record OpenPlacement(UUID stackId, UUID cymbalId, int position) {}

  private final JdbcClient jdbc;

  JdbcStorageUnitRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<StorageUnit> findAll() {
    return load("true", Map.of());
  }

  @Override
  public Optional<StorageUnit> findById(UUID id) {
    return load("u.id = :id", Map.of("id", id)).stream().findFirst();
  }

  @Override
  public Optional<StorageUnit> findByStack(UUID stackId) {
    return load(
            """
            u.id in (select s.unit_id from storage.stack s
                     where s.id = :id and s.removed_at is null)
            """,
            Map.of("id", stackId))
        .stream()
        .findFirst();
  }

  @Override
  public Optional<StorageUnit> findByCymbal(UUID cymbalId) {
    return load(
            """
            u.id in (select s.unit_id from storage.stack s
                     join storage.placement p on p.stack_id = s.id
                     where p.cymbal_id = :id and p.ended_at is null)
            """,
            Map.of("id", cymbalId))
        .stream()
        .findFirst();
  }

  /** The condition is always a constant of this class, never user input. */
  private List<StorageUnit> load(String condition, Map<String, ?> params) {
    String units = " from storage.unit u where u.removed_at is null and " + condition;
    Map<UUID, List<UUID>> contents = new HashMap<>();
    // Units first: if a move commits in between, the outdated version makes the later save fail.
    var rows =
        jdbc.sql(
                "select u.id, u.name, u.kind, u.max_weight_grams, u.notes, u.version"
                    + units
                    + " order by lower(u.name)")
            .params(params)
            .query((rs, _) ->
                Map.entry(
                    rs.getObject("id", UUID.class),
                    Map.entry(
                        new UnitDetails(
                            rs.getString("name"),
                            UnitKind.valueOf(rs.getString("kind")),
                            rs.getObject("max_weight_grams", Integer.class),
                            rs.getString("notes")),
                        rs.getLong("version"))))
            .list();
    if (rows.isEmpty()) {
      return List.of();
    }
    List<UUID> unitIds = rows.stream().map(Map.Entry::getKey).toList();
    List<StackRow> stacks =
        jdbc.sql(
                """
                select id, unit_id, name, max_cymbals, max_diameter_inches, allowed_types, notes
                from storage.stack where unit_id in (:units) and removed_at is null
                order by sort_order
                """)
            .param("units", unitIds)
            .query((rs, _) ->
                new StackRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("unit_id", UUID.class),
                    new StackSettings(
                        rs.getString("name"),
                        rs.getInt("max_cymbals"),
                        rs.getBigDecimal("max_diameter_inches"),
                        Set.of((String[]) rs.getArray("allowed_types").getArray()),
                        rs.getString("notes"))))
            .list();
    openPlacements(unitIds)
        .forEach(
            p -> contents.computeIfAbsent(p.stackId(), _ -> new ArrayList<>()).add(p.cymbalId()));
    return rows.stream()
        .map(row ->
            StorageUnit.reconstitute(
                row.getKey(),
                row.getValue().getKey(),
                stacks.stream()
                    .filter(stack -> stack.unitId().equals(row.getKey()))
                    .map(stack ->
                        new Stack(
                            stack.id(),
                            stack.settings(),
                            contents.getOrDefault(stack.id(), List.of())))
                    .toList(),
                row.getValue().getValue()))
        .toList();
  }

  @Override
  public void save(StorageUnit unit, Instant now) {
    writeUnit(unit);
    writeStacks(unit, now);
    writePlacements(unit, now);
  }

  @Override
  public void remove(StorageUnit unit, Instant now) {
    writeUnit(unit);
    jdbc.sql(
            "update storage.stack set removed_at = :now where unit_id = :id and removed_at is null")
        .param("now", Timestamp.from(now))
        .param("id", unit.id())
        .update();
    jdbc.sql("update storage.unit set removed_at = :now where id = :id")
        .param("now", Timestamp.from(now))
        .param("id", unit.id())
        .update();
  }

  /** Claims the next version of the unit, or fails if someone else already has. */
  private void writeUnit(StorageUnit unit) {
    String sql =
        unit.version() == null
            ? """
            insert into storage.unit (id, name, kind, max_weight_grams, notes, version)
            values (:id, :name, :kind, :weight, :notes, 0)
            """
            : """
            update storage.unit set name = :name, kind = :kind, max_weight_grams = :weight,
              notes = :notes, version = version + 1
            where id = :id and version = :version and removed_at is null
            """;
    int written =
        jdbc.sql(sql)
            .param("id", unit.id())
            .param("name", unit.details().name())
            .param("kind", unit.details().kind().name())
            .param("weight", unit.details().maxWeightGrams())
            .param("notes", unit.details().notes())
            .param("version", unit.version())
            .update();
    if (written == 0) {
      throw new ConflictException(
          "stale_version", "This storage unit was changed in the meantime. Reload and try again");
    }
  }

  private void writeStacks(StorageUnit unit, Instant now) {
    List<UUID> kept = new ArrayList<>(unit.stacks().stream().map(Stack::id).toList());
    // Never matches a stack, and keeps the list valid in SQL when no stack is left.
    kept.add(unit.id());
    jdbc.sql(
            """
            update storage.stack set removed_at = :now
            where unit_id = :unit and removed_at is null and id not in (:kept)
            """)
        .param("now", Timestamp.from(now))
        .param("unit", unit.id())
        .param("kept", kept)
        .update();
    int order = 0;
    for (Stack stack : unit.stacks()) {
      StackSettings settings = stack.settings();
      jdbc.sql(
              """
              insert into storage.stack (id, unit_id, name, sort_order, max_cymbals,
                max_diameter_inches, allowed_types, notes)
              values (:id, :unit, :name, :order, :maxCymbals, :maxDiameter,
                string_to_array(:types, ','), :notes)
              on conflict (id) do update set name = excluded.name, sort_order = excluded.sort_order,
                max_cymbals = excluded.max_cymbals,
                max_diameter_inches = excluded.max_diameter_inches,
                allowed_types = excluded.allowed_types, notes = excluded.notes
              """)
          .param("id", stack.id())
          .param("unit", unit.id())
          .param("name", settings.name())
          .param("order", order++)
          .param("maxCymbals", settings.maxCymbals())
          .param("maxDiameter", settings.maxDiameterInches())
          .param("types", String.join(",", settings.allowedTypes()))
          .param("notes", settings.notes())
          .update();
    }
  }

  /** Closes and opens placements where cymbals changed stacks, and only renumbers the others. */
  private void writePlacements(StorageUnit unit, Instant now) {
    Map<UUID, OpenPlacement> before = new HashMap<>();
    openPlacements(List.of(unit.id())).forEach(p -> before.put(p.cymbalId(), p));
    List<OpenPlacement> opened = new ArrayList<>();
    for (Stack stack : unit.stacks()) {
      for (int position = 0; position < stack.cymbals().size(); position++) {
        OpenPlacement after =
            new OpenPlacement(stack.id(), stack.cymbals().get(position), position);
        OpenPlacement current = before.get(after.cymbalId());
        if (current == null || !current.stackId().equals(after.stackId())) {
          opened.add(after);
        } else {
          before.remove(after.cymbalId());
          if (current.position() != position) {
            jdbc.sql(
                    """
                    update storage.placement set position = :position
                    where cymbal_id = :cymbal and ended_at is null
                    """)
                .param("position", position)
                .param("cymbal", after.cymbalId())
                .update();
          }
        }
      }
    }
    for (UUID left : before.keySet()) {
      jdbc.sql(
              """
              update storage.placement set ended_at = :now, position = null
              where cymbal_id = :cymbal and ended_at is null
              """)
          .param("now", Timestamp.from(now))
          .param("cymbal", left)
          .update();
    }
    for (OpenPlacement placement : opened) {
      jdbc.sql(
              """
              insert into storage.placement (id, cymbal_id, stack_id, position, placed_at)
              values (:id, :cymbal, :stack, :position, :now)
              """)
          .param("id", UUID.randomUUID())
          .param("cymbal", placement.cymbalId())
          .param("stack", placement.stackId())
          .param("position", placement.position())
          .param("now", Timestamp.from(now))
          .update();
    }
  }

  private List<OpenPlacement> openPlacements(List<UUID> unitIds) {
    return jdbc.sql(
            """
            select p.stack_id, p.cymbal_id, p.position from storage.placement p
            join storage.stack s on s.id = p.stack_id
            where s.unit_id in (:units) and p.ended_at is null
            order by p.stack_id, p.position
            """)
        .param("units", unitIds)
        .query((rs, _) ->
            new OpenPlacement(
                rs.getObject("stack_id", UUID.class),
                rs.getObject("cymbal_id", UUID.class),
                rs.getInt("position")))
        .list();
  }
}
