package com.cymbalvault.sales.infrastructure;

import com.cymbalvault.sales.domain.ExportField;
import com.cymbalvault.sales.domain.ExportTemplate;
import com.cymbalvault.sales.domain.ExportTemplate.Column;
import com.cymbalvault.sales.domain.SellingSetup;
import com.cymbalvault.sales.domain.SellingSetupRepository;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JdbcSellingSetupRepository implements SellingSetupRepository {

  private final JdbcClient jdbc;

  JdbcSellingSetupRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  @Transactional(readOnly = true)
  public SellingSetup current() {
    List<Column> columns =
        jdbc.sql("select name, field from sales.template_column order by position")
            .query((rs, _) -> {
              String field = rs.getString("field");
              return new Column(
                  rs.getString("name"), field == null ? null : ExportField.valueOf(field));
            })
            .list();
    return jdbc.sql("select * from sales.setup")
        .query((rs, _) ->
            new SellingSetup(
                rs.getString("location"),
                rs.getString("category"),
                rs.getObject("margin_percent", Integer.class),
                rs.getString("photo_folder"),
                columns.isEmpty()
                    ? null
                    : new ExportTemplate(columns, rs.getString("separator").charAt(0))))
        .optional()
        .orElse(SellingSetup.EMPTY);
  }

  @Override
  @Transactional
  public void save(SellingSetup setup) {
    ExportTemplate template = setup.template();
    jdbc.sql(
            """
            insert into sales.setup (location, category, margin_percent, photo_folder, separator)
            values (:location, :category, :margin, :folder, :separator)
            on conflict (only_row) do update set
                location = excluded.location, category = excluded.category,
                margin_percent = excluded.margin_percent,
                photo_folder = excluded.photo_folder, separator = excluded.separator
            """)
        .param("location", setup.location())
        .param("category", setup.category())
        .param("margin", setup.marginPercent())
        .param("folder", setup.photoFolder())
        .param("separator", template == null ? null : String.valueOf(template.separator()))
        .update();
    jdbc.sql("delete from sales.template_column").update();
    if (template != null) {
      int position = 0;
      for (Column column : template.columns()) {
        jdbc.sql("insert into sales.template_column values (:position, :name, :field)")
            .param("position", position++)
            .param("name", column.name())
            .param("field", column.field() == null ? null : column.field().name())
            .update();
      }
    }
  }
}
