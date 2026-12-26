package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.storage.application.MovementLog;
import com.cymbalvault.storage.domain.StorageMovement;
import com.cymbalvault.storage.domain.StorageMovement.Kind;
import com.cymbalvault.storage.domain.StorageMovement.Place;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMovementLog implements MovementLog {

  private static final Place NOWHERE = new Place(null, null, null);

  private static final String SELECT =
      """
      select m.cymbal_id, m.kind, m.reason, m.occurred_at,
        coalesce(fu.name, 'Drawer ' || fd.number) as from_unit,
        coalesce(fs.name, 'C' || fc.number) as from_place, m.from_front_to_back,
        coalesce(tu.name, 'Drawer ' || td.number) as to_unit,
        coalesce(ts.name, 'C' || tc.number) as to_place, m.to_front_to_back
      from storage.movement m
      left join storage.stack fs on fs.id = m.from_stack_id
      left join storage.unit fu on fu.id = fs.unit_id
      left join storage.compartment fc on fc.id = m.from_compartment_id
      left join storage.drawer fd on fd.id = fc.drawer_id
      left join storage.stack ts on ts.id = m.to_stack_id
      left join storage.unit tu on tu.id = ts.unit_id
      left join storage.compartment tc on tc.id = m.to_compartment_id
      left join storage.drawer td on td.id = tc.drawer_id
      """;

  private final JdbcClient jdbc;

  JdbcMovementLog(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(StorageMovement movement) {
    Place from = movement.from() == null ? NOWHERE : movement.from();
    Place to = movement.to() == null ? NOWHERE : movement.to();
    jdbc.sql(
            """
            insert into storage.movement (id, cymbal_id, kind, from_stack_id, from_compartment_id,
              from_front_to_back, to_stack_id, to_compartment_id, to_front_to_back, reason,
              occurred_at)
            values (:id, :cymbal, :kind, :fromStack, :fromCompartment, :fromIndex, :toStack,
              :toCompartment, :toIndex, :reason, :now)
            """)
        .param("id", movement.id())
        .param("cymbal", movement.cymbalId())
        .param("kind", movement.kind().name())
        .param("fromStack", from.stackId())
        .param("fromCompartment", from.compartmentId())
        .param("fromIndex", from.frontToBack())
        .param("toStack", to.stackId())
        .param("toCompartment", to.compartmentId())
        .param("toIndex", to.frontToBack())
        .param("reason", movement.reason())
        .param("now", Timestamp.from(movement.occurredAt()))
        .update();
  }

  @Override
  public List<Entry> of(UUID cymbalId) {
    return jdbc.sql(SELECT + " where m.cymbal_id = :id order by m.sequence desc")
        .param("id", cymbalId)
        .query(JdbcMovementLog::entry)
        .list();
  }

  @Override
  public List<Entry> latest(int count) {
    return jdbc.sql(SELECT + " order by m.sequence desc limit :count")
        .param("count", count)
        .query(JdbcMovementLog::entry)
        .list();
  }

  @Override
  public List<TakenOut> takenOut() {
    return jdbc.sql(
            """
            select last.* from (
              select distinct on (cymbal_id) cymbal_id, kind, from_compartment_id,
                from_front_to_back, reason, occurred_at
              from storage.movement order by cymbal_id, sequence desc
            ) last
            where last.kind = 'TAKEN_OUT' and not exists (
              select 1 from storage.placement p where p.cymbal_id = last.cymbal_id
                and (p.ended_at is null or p.placed_at > last.occurred_at))
            order by last.occurred_at desc
            """)
        .query((rs, _) ->
            new TakenOut(
                rs.getObject("cymbal_id", UUID.class),
                rs.getObject("from_compartment_id", UUID.class),
                rs.getInt("from_front_to_back"),
                rs.getString("reason"),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  private static Entry entry(ResultSet rs, int row) throws SQLException {
    return new Entry(
        rs.getObject("cymbal_id", UUID.class),
        Kind.valueOf(rs.getString("kind")),
        place(rs, "from"),
        place(rs, "to"),
        rs.getString("reason"),
        rs.getObject("occurred_at", OffsetDateTime.class).toInstant());
  }

  private static NamedPlace place(ResultSet rs, String side) throws SQLException {
    String unit = rs.getString(side + "_unit");
    return unit == null
        ? null
        : new NamedPlace(
            unit,
            rs.getString(side + "_place"),
            rs.getObject(side + "_front_to_back", Integer.class));
  }
}
