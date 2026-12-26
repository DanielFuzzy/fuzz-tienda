package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.storage.domain.CompartmentLimits;
import com.cymbalvault.storage.domain.DrawerSettings;
import com.cymbalvault.storage.domain.StorageCompartment;
import com.cymbalvault.storage.domain.StorageDrawer;
import com.cymbalvault.storage.domain.StorageDrawerRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Stores a drawer with its contents. Every save raises the version of the drawer, also when only
 * its contents changed, which is what makes concurrent moves safe (ADR 0021).
 */
@Repository
class JdbcStorageDrawerRepository implements StorageDrawerRepository {

  private record DrawerRow(UUID id, int number, DrawerSettings settings, long version) {}

  private record Standing(UUID cymbalId, UUID compartmentId, int frontToBack) {}

  private final JdbcClient jdbc;

  JdbcStorageDrawerRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<StorageDrawer> findAll() {
    // Drawers first: if a move commits in between, the outdated version makes a later save fail.
    return jdbc
        .sql(
            """
            select id, number, limit_grams, limit_verified, notes, version
            from storage.drawer order by number
            """)
        .query((rs, _) ->
            new DrawerRow(
                rs.getObject("id", UUID.class),
                rs.getInt("number"),
                new DrawerSettings(
                    rs.getInt("limit_grams"),
                    rs.getBoolean("limit_verified"),
                    rs.getString("notes")),
                rs.getLong("version")))
        .list()
        .stream()
        .map(this::withContents)
        .toList();
  }

  @Override
  public Optional<StorageDrawer> findById(UUID id) {
    return findAll().stream().filter(drawer -> drawer.id().equals(id)).findFirst();
  }

  @Override
  public Optional<StorageDrawer> findByCymbal(UUID cymbalId) {
    return findAll().stream()
        .filter(drawer -> drawer.compartmentOf(cymbalId).isPresent())
        .findFirst();
  }

  private StorageDrawer withContents(DrawerRow row) {
    List<Standing> contents = contentsOf(row.id());
    List<StorageCompartment> compartments =
        jdbc.sql(
                """
                select id, number, max_weight_grams, max_cymbals, max_diameter_inches, notes
                from storage.compartment where drawer_id = :drawer order by number
                """)
            .param("drawer", row.id())
            .query((rs, _) -> {
              UUID id = rs.getObject("id", UUID.class);
              return new StorageCompartment(
                  id,
                  rs.getInt("number"),
                  new CompartmentLimits(
                      rs.getObject("max_weight_grams", Integer.class),
                      rs.getObject("max_cymbals", Integer.class),
                      rs.getBigDecimal("max_diameter_inches"),
                      rs.getString("notes")),
                  contents.stream()
                      .filter(each -> each.compartmentId().equals(id))
                      .map(Standing::cymbalId)
                      .toList());
            })
            .list();
    return new StorageDrawer(row.id(), row.number(), row.settings(), compartments, row.version());
  }

  private List<Standing> contentsOf(UUID drawerId) {
    return jdbc.sql(
            """
            select p.cymbal_id, p.compartment_id, p.front_to_back from storage.placement p
            join storage.compartment c on c.id = p.compartment_id
            where c.drawer_id = :drawer and p.ended_at is null
            order by p.compartment_id, p.front_to_back
            """)
        .param("drawer", drawerId)
        .query((rs, _) ->
            new Standing(
                rs.getObject("cymbal_id", UUID.class),
                rs.getObject("compartment_id", UUID.class),
                rs.getInt("front_to_back")))
        .list();
  }

  @Override
  public void save(StorageDrawer drawer, Instant now) {
    writeDrawer(drawer);
    writeLimits(drawer);
    writeContents(drawer, now);
  }

  /** Claims the next version of the drawer, or fails if someone else already has. */
  private void writeDrawer(StorageDrawer drawer) {
    int written =
        jdbc.sql(
                """
                update storage.drawer set limit_grams = :limit, limit_verified = :verified,
                  notes = :notes, version = version + 1
                where id = :id and version = :version
                """)
            .param("limit", drawer.settings().limitGrams())
            .param("verified", drawer.settings().limitVerified())
            .param("notes", drawer.settings().notes())
            .param("id", drawer.id())
            .param("version", drawer.version())
            .update();
    if (written == 0) {
      throw new ConflictException(
          "stale_version", "This drawer was changed in the meantime. Reload and try again");
    }
  }

  private void writeLimits(StorageDrawer drawer) {
    for (StorageCompartment compartment : drawer.compartments()) {
      CompartmentLimits limits = compartment.limits();
      jdbc.sql(
              """
              update storage.compartment set max_weight_grams = :weight, max_cymbals = :cymbals,
                max_diameter_inches = :diameter, notes = :notes
              where id = :id
              """)
          .param("weight", limits.maxWeightGrams())
          .param("cymbals", limits.maxCymbals())
          .param("diameter", limits.maxDiameterInches())
          .param("notes", limits.notes())
          .param("id", compartment.id())
          .update();
    }
  }

  /** Closes and opens stays where cymbals changed compartments, and only renumbers the others. */
  private void writeContents(StorageDrawer drawer, Instant now) {
    Map<UUID, Standing> before = new HashMap<>();
    contentsOf(drawer.id()).forEach(each -> before.put(each.cymbalId(), each));
    List<Standing> opened = new ArrayList<>();
    for (StorageCompartment compartment : drawer.compartments()) {
      for (int index = 0; index < compartment.frontToBack().size(); index++) {
        Standing after =
            new Standing(compartment.frontToBack().get(index), compartment.id(), index);
        Standing current = before.get(after.cymbalId());
        if (current == null || !current.compartmentId().equals(after.compartmentId())) {
          opened.add(after);
          continue;
        }
        before.remove(after.cymbalId());
        if (current.frontToBack() != index) {
          jdbc.sql(
                  """
                  update storage.placement set front_to_back = :index
                  where cymbal_id = :cymbal and ended_at is null
                  """)
              .param("index", index)
              .param("cymbal", after.cymbalId())
              .update();
        }
      }
    }
    for (UUID left : before.keySet()) {
      jdbc.sql(
              """
              update storage.placement set ended_at = :now, front_to_back = null
              where cymbal_id = :cymbal and ended_at is null
              """)
          .param("now", Timestamp.from(now))
          .param("cymbal", left)
          .update();
    }
    for (Standing standing : opened) {
      jdbc.sql(
              """
              insert into storage.placement (id, cymbal_id, compartment_id, front_to_back, placed_at)
              values (:id, :cymbal, :compartment, :index, :now)
              """)
          .param("id", UUID.randomUUID())
          .param("cymbal", standing.cymbalId())
          .param("compartment", standing.compartmentId())
          .param("index", standing.frontToBack())
          .param("now", Timestamp.from(now))
          .update();
    }
  }
}
