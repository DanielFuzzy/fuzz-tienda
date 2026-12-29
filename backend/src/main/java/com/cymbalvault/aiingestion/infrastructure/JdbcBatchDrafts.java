package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.BatchDrafts;
import com.cymbalvault.aiingestion.application.Sheet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcBatchDrafts implements BatchDrafts {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  JdbcBatchDrafts(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void add(UUID batchId, UUID draftId, int position) {
    jdbc.sql(
            """
            insert into aiingestion.batch_draft (draft_id, batch_id, position)
            values (:draft, :batch, :position)
            """)
        .param("draft", draftId)
        .param("batch", batchId)
        .param("position", position)
        .update();
  }

  @Override
  public List<BatchDraft> of(UUID batchId) {
    return jdbc.sql(
            """
            select b.draft_id, b.sheet, coalesce(b.form_hash <> md5(s.form), false) as changed
            from aiingestion.batch_draft b join aiingestion.session s on s.id = b.draft_id
            where b.batch_id = :batch order by b.position
            """)
        .param("batch", batchId)
        .query((rs, _) -> {
          String sheet = rs.getString("sheet");
          return new BatchDraft(
              rs.getObject("draft_id", UUID.class),
              sheet == null ? null : json.readValue(sheet, Sheet.class),
              rs.getBoolean("changed"));
        })
        .list();
  }

  @Override
  public Optional<UUID> batchOf(UUID draftId) {
    return jdbc.sql("select batch_id from aiingestion.batch_draft where draft_id = :draft")
        .param("draft", draftId)
        .query(UUID.class)
        .optional();
  }

  @Override
  public Optional<String> noteAbout(UUID draftId) {
    return jdbc.sql(
            """
            select b.note from aiingestion.batch b
            join aiingestion.batch_draft d on d.batch_id = b.id
            where d.draft_id = :draft and b.note is not null
            """)
        .param("draft", draftId)
        .query(String.class)
        .optional();
  }

  @Override
  public void saveSheet(UUID draftId, Sheet sheet, String form) {
    jdbc.sql(
            """
            update aiingestion.batch_draft set sheet = :sheet, form_hash = md5(:form)
            where draft_id = :draft
            """)
        .param("sheet", json.writeValueAsString(sheet))
        .param("form", form)
        .param("draft", draftId)
        .update();
    jdbc.sql("update aiingestion.session set form = :form where id = :draft")
        .param("form", form)
        .param("draft", draftId)
        .update();
  }
}
