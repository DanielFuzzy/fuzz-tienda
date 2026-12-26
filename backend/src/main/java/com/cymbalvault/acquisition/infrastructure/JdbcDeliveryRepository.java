package com.cymbalvault.acquisition.infrastructure;

import com.cymbalvault.acquisition.domain.Delivery;
import com.cymbalvault.acquisition.domain.Delivery.Plan;
import com.cymbalvault.acquisition.domain.DeliveryRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDeliveryRepository implements DeliveryRepository {

  private static final String SELECT =
      """
      select delivery.* from acquisition.delivery
      join acquisition.record on record.id = delivery.acquisition_id
      where record.removed_at is null
      """;

  private final JdbcClient jdbc;

  JdbcDeliveryRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void save(Delivery delivery) {
    Plan plan = delivery.plan();
    jdbc.sql(
            """
            insert into acquisition.delivery
                (acquisition_id, shipped, expected_from, expected_by, carrier, tracking_number,
                 arrived_on)
            values (:id, :shipped, :from, :by, :carrier, :tracking, :arrived)
            on conflict (acquisition_id) do update set
                shipped = excluded.shipped, expected_from = excluded.expected_from,
                expected_by = excluded.expected_by, carrier = excluded.carrier,
                tracking_number = excluded.tracking_number, arrived_on = excluded.arrived_on
            """)
        .param("id", delivery.acquisitionId())
        .param("shipped", plan.shipped())
        .param("from", plan.expectedFrom())
        .param("by", plan.expectedBy())
        .param("carrier", plan.carrier())
        .param("tracking", plan.trackingNumber())
        .param("arrived", delivery.arrivedOn())
        .update();
  }

  @Override
  public void remove(UUID acquisitionId) {
    jdbc.sql("delete from acquisition.delivery where acquisition_id = :id")
        .param("id", acquisitionId)
        .update();
  }

  @Override
  public Optional<Delivery> find(UUID acquisitionId) {
    return jdbc.sql(SELECT + " and delivery.acquisition_id = :id")
        .param("id", acquisitionId)
        .query(JdbcDeliveryRepository::delivery)
        .optional();
  }

  @Override
  public List<Delivery> findAll() {
    return jdbc.sql(SELECT).query(JdbcDeliveryRepository::delivery).list();
  }

  private static Delivery delivery(ResultSet rs, int row) throws SQLException {
    return new Delivery(
        rs.getObject("acquisition_id", UUID.class),
        new Plan(
            rs.getBoolean("shipped"),
            rs.getObject("expected_from", LocalDate.class),
            rs.getObject("expected_by", LocalDate.class),
            rs.getString("carrier"),
            rs.getString("tracking_number")),
        rs.getObject("arrived_on", LocalDate.class));
  }
}
