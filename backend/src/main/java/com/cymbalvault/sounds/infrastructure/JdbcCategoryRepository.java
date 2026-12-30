package com.cymbalvault.sounds.infrastructure;

import com.cymbalvault.sounds.domain.Category;
import com.cymbalvault.sounds.domain.CategoryRepository;
import com.cymbalvault.sounds.domain.CategoryUse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCategoryRepository implements CategoryRepository {

  private final JdbcClient jdbc;

  JdbcCategoryRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Category> all() {
    return jdbc.sql("select * from sounds.category order by built_in desc, id")
        .query((rs, _) -> category(rs))
        .list();
  }

  @Override
  public void add(Category category) {
    jdbc.sql(
            """
            insert into sounds.category (id, key, label, built_in)
            values (:id, :key, :label, :builtIn)
            """)
        .param("id", category.id())
        .param("key", category.key())
        .param("label", category.label())
        .param("builtIn", category.builtIn())
        .update();
  }

  @Override
  public Map<String, List<CategoryUse>> uses() {
    Map<String, List<CategoryUse>> found = new HashMap<>();
    jdbc.sql(
            """
            select * from sounds.category_use join sounds.category on category.id = category_id
            order by cymbal_type, position
            """)
        .query(rs -> {
          found
              .computeIfAbsent(rs.getString("cymbal_type"), _ -> new ArrayList<>())
              .add(
                  new CategoryUse(
                      category(rs),
                      rs.getBoolean("required"),
                      rs.getInt("position"),
                      rs.getBoolean("active"),
                      rs.getObject("x", Double.class),
                      rs.getObject("y", Double.class)));
        });
    return found;
  }

  @Override
  public void replaceUses(String cymbalType, List<CategoryUse> uses) {
    jdbc.sql("delete from sounds.category_use where cymbal_type = :type")
        .param("type", cymbalType)
        .update();
    for (CategoryUse use : uses) {
      jdbc.sql(
              """
              insert into sounds.category_use
                  (cymbal_type, category_id, required, position, active, x, y)
              values (:type, :category, :required, :position, :active, :x, :y)
              """)
          .param("type", cymbalType)
          .param("category", use.category().id())
          .param("required", use.required())
          .param("position", use.position())
          .param("active", use.active())
          .param("x", use.x())
          .param("y", use.y())
          .update();
    }
  }

  private static Category category(ResultSet rs) throws SQLException {
    return new Category(
        rs.getObject("id", UUID.class),
        rs.getString("key"),
        rs.getString("label"),
        rs.getBoolean("built_in"));
  }
}
