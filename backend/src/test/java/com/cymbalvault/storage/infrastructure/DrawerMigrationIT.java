package com.cymbalvault.storage.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Upgrades a database that already has stacks, with cymbals in them and a history. */
@IntegrationTest
class DrawerMigrationIT {

  private static final String STAYS =
      "select id::text, cymbal_id::text, stack_id::text, position, placed_at::text,"
          + " ended_at::text from storage.placement order by id";

  @Autowired JdbcTemplate shared;
  @Autowired JdbcConnectionDetails connection;

  @Test
  void keepsStacksAsTheyAreAndAddsTwoEmptyDrawers() {
    shared.execute("drop database if exists before_drawers");
    shared.execute("create database before_drawers");
    var source =
        new DriverManagerDataSource(
            connection.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/before_drawers$1"),
            connection.getUsername(),
            connection.getPassword());
    Flyway.configure().dataSource(source).target("15").load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(source);
    jdbc.execute(
        """
        insert into collection.manufacturer (id, name, version)
        values ('00000000-0000-0000-0000-000000000001', 'Paiste', 0);
        insert into collection.cymbal_model
          (id, manufacturer_id, product_line, name, type, diameter_inches, version)
        values ('00000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000001',
          '2002', 'Crash', 'CRASH', 18, 0);
        insert into collection.cymbal_asset (id, model_id, weight_grams, registered_at, version)
        values ('00000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-000000000002',
            1500, now(), 0),
          ('00000000-0000-0000-0000-00000000000b', '00000000-0000-0000-0000-000000000002',
            null, now(), 0);
        insert into storage.unit (id, name, kind, notes, version)
        values ('00000000-0000-0000-0000-000000000003', 'Drawer 1', 'CASE', 'My notes', 7);
        insert into storage.stack (id, unit_id, name, sort_order, max_cymbals, allowed_types)
        values ('00000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000003',
          'C1', 0, 5, '{}');
        insert into storage.placement (id, cymbal_id, stack_id, position, placed_at, ended_at)
        values ('00000000-0000-0000-0000-0000000000c1', '00000000-0000-0000-0000-00000000000a',
            '00000000-0000-0000-0000-000000000004', null, '2026-01-01Z', '2026-02-01Z'),
          ('00000000-0000-0000-0000-0000000000c2', '00000000-0000-0000-0000-00000000000a',
            '00000000-0000-0000-0000-000000000004', 0, '2026-03-01Z', null),
          ('00000000-0000-0000-0000-0000000000c3', '00000000-0000-0000-0000-00000000000b',
            '00000000-0000-0000-0000-000000000004', 1, '2026-03-02Z', null);
        """);
    List<Map<String, Object>> before = jdbc.queryForList(STAYS);

    Flyway flyway = Flyway.configure().dataSource(source).load();
    assertThat(flyway.migrate().success).isTrue();
    assertThat(flyway.migrate().migrationsExecuted).isZero();

    // Nothing is taken for front-to-back, not even in a unit that is called like a drawer.
    assertThat(jdbc.queryForList(STAYS)).isEqualTo(before);
    assertThat(count(jdbc, "storage.placement where compartment_id is not null")).isZero();
    assertThat(jdbc.queryForObject("select notes from storage.unit", String.class))
        .isEqualTo("My notes");
    // Nobody recorded that this weight was measured.
    assertThat(count(jdbc, "collection.cymbal_asset where weight_grams = 1500")).isEqualTo(1);
    assertThat(count(jdbc, "collection.cymbal_asset where weight_source is not null")).isZero();

    assertThat(
            jdbc.queryForList(
                "select d.number || '-' || c.number from storage.drawer d"
                    + " join storage.compartment c on c.drawer_id = d.id"
                    + " order by d.number, c.number",
                String.class))
        .hasSize(16)
        .startsWith("1-1", "1-2")
        .endsWith("2-7", "2-8");
  }

  private static int count(JdbcTemplate jdbc, String from) {
    return jdbc.queryForObject("select count(*) from " + from, Integer.class);
  }
}
