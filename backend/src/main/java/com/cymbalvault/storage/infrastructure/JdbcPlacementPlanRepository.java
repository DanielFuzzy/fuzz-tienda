package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.storage.domain.PlacementPlan;
import com.cymbalvault.storage.domain.PlacementPlanRepository;
import com.cymbalvault.storage.domain.PlannedCymbal;
import com.cymbalvault.storage.domain.PlannedPlace;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The status is stored next to what it follows from, so that it can be read in the database. */
@Repository
class JdbcPlacementPlanRepository implements PlacementPlanRepository {

  private record PlanRow(
      UUID id,
      Instant createdAt,
      boolean complete,
      boolean cancelled,
      String madeFor,
      long version) {}

  private final JdbcClient jdbc;

  JdbcPlacementPlanRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(PlacementPlan plan) {
    jdbc.sql(
            """
            insert into storage.placement_plan (id, status, complete, made_for, created_at, version)
            values (:id, :status, :complete, :madeFor, :createdAt, 0)
            """)
        .param("id", plan.id())
        .param("status", plan.status().name())
        .param("complete", plan.isComplete())
        .param("madeFor", plan.madeFor())
        .param("createdAt", plan.createdAt().atOffset(ZoneOffset.UTC))
        .update();
    writeCymbals(plan);
  }

  @Override
  public void save(PlacementPlan plan) {
    int changed =
        jdbc.sql(
                """
                update storage.placement_plan set status = :status, complete = :complete,
                  made_for = :madeFor, version = version + 1
                where id = :id and version = :version
                """)
            .param("status", plan.status().name())
            .param("complete", plan.isComplete())
            .param("madeFor", plan.madeFor())
            .param("id", plan.id())
            .param("version", plan.version())
            .update();
    if (changed == 0) {
      throw new OptimisticLockingFailureException("Plan " + plan.id() + " has changed");
    }
    writeCymbals(plan);
  }

  private void writeCymbals(PlacementPlan plan) {
    jdbc.sql("delete from storage.planned_cymbal where plan_id = :plan")
        .param("plan", plan.id())
        .update();
    int position = 0;
    for (PlannedCymbal each : plan.cymbals()) {
      PlannedPlace place = each.place();
      jdbc.sql(
              """
              insert into storage.planned_cymbal
                  (plan_id, key, position, cymbal_id, name, type, diameter_inches, weight_grams,
                   measured, drawer_id, compartment, in_front, chosen_by_owner, placed_at)
              values (:plan, :key, :position, :cymbal, :name, :type, :diameter, :weight, :measured,
                  :drawer, :compartment, cast(string_to_array(:inFront, ',') as uuid[]), :chosen,
                  :placedAt)
              """)
          .param("plan", plan.id())
          .param("key", each.key())
          .param("position", position++)
          .param("cymbal", each.cymbalId())
          .param("name", each.name())
          .param("type", each.type())
          .param("diameter", each.diameterInches())
          .param("weight", each.weightGrams())
          .param("measured", each.measured())
          .param("drawer", place == null ? null : place.drawerId())
          .param("compartment", place == null ? null : place.compartment())
          .param(
              "inFront",
              place == null
                  ? ""
                  : place.inFront().stream().map(UUID::toString).collect(Collectors.joining(",")))
          .param("chosen", each.chosenByOwner())
          .param(
              "placedAt", each.placedAt() == null ? null : each.placedAt().atOffset(ZoneOffset.UTC))
          .update();
    }
  }

  @Override
  public Optional<PlacementPlan> findById(UUID id) {
    return find("p.id = :id", id).stream().findFirst();
  }

  @Override
  public List<PlacementPlan> findWaitingFor(UUID cymbalId) {
    return find(
        """
        exists (select 1 from storage.planned_cymbal c
          where c.plan_id = p.id and c.cymbal_id = :id and c.placed_at is null)
        """,
        cymbalId);
  }

  @Override
  public List<PlacementPlan> findUnfinished() {
    return find(
        """
        p.status <> 'CANCELLED' and exists (select 1 from storage.planned_cymbal c
          where c.plan_id = p.id and c.cymbal_id is not null and c.placed_at is null)
        """,
        null);
  }

  private List<PlacementPlan> find(String condition, UUID id) {
    var query =
        jdbc.sql(
            "select p.* from storage.placement_plan p where "
                + condition
                + " order by p.created_at desc, p.id");
    return (id == null ? query : query.param("id", id))
            .query((rs, _) ->
                new PlanRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                    rs.getBoolean("complete"),
                    rs.getString("status").equals(PlacementPlan.Status.CANCELLED.name()),
                    rs.getString("made_for"),
                    rs.getLong("version")))
            .list()
            .stream()
            .map(row ->
                new PlacementPlan(
                    row.id(),
                    row.createdAt(),
                    row.complete(),
                    row.cancelled(),
                    row.madeFor(),
                    cymbals(row.id()),
                    row.version()))
            .toList();
  }

  private List<PlannedCymbal> cymbals(UUID planId) {
    return jdbc.sql("select * from storage.planned_cymbal where plan_id = :plan order by position")
        .param("plan", planId)
        .query((rs, _) -> cymbal(rs))
        .list();
  }

  private static PlannedCymbal cymbal(ResultSet rs) throws SQLException {
    UUID drawer = rs.getObject("drawer_id", UUID.class);
    OffsetDateTime placedAt = rs.getObject("placed_at", OffsetDateTime.class);
    return new PlannedCymbal(
        rs.getObject("key", UUID.class),
        rs.getObject("cymbal_id", UUID.class),
        rs.getString("name"),
        rs.getString("type"),
        rs.getBigDecimal("diameter_inches"),
        rs.getObject("weight_grams", Integer.class),
        rs.getBoolean("measured"),
        drawer == null
            ? null
            : new PlannedPlace(
                drawer,
                rs.getInt("compartment"),
                List.of((UUID[]) rs.getArray("in_front").getArray())),
        rs.getBoolean("chosen_by_owner"),
        placedAt == null ? null : placedAt.toInstant());
  }
}
