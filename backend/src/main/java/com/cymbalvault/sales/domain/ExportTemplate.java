package com.cymbalvault.sales.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** The columns of the publishing program's own template, and what goes into each of them. */
public record ExportTemplate(List<Column> columns, char separator) {

  public static final int MOST_COLUMNS = 100;

  /**
   * @param field null for a column that stays empty
   */
  public record Column(String name, ExportField field) {}

  public ExportTemplate {
    columns = List.copyOf(columns);
    if (columns.isEmpty() || columns.size() > MOST_COLUMNS) {
      throw new RuleViolationException(
          "template_unusable", "This file has no column names in its first line");
    }
    if (separator != ',' && separator != ';' && separator != '\t') {
      throw new RuleViolationException(
          "template_unusable", "This file has no column names in its first line");
    }
    Set<ExportField> used = EnumSet.noneOf(ExportField.class);
    columns.stream()
        .map(Column::field)
        .filter(Objects::nonNull)
        .forEach(field -> {
          if (!used.add(field)) {
            throw new RuleViolationException(
                "field_twice", "Two columns can't have the same content");
          }
        });
  }

  /** Whether a file made with it would have everything the publishing program needs. */
  public boolean complete() {
    return EnumSet.allOf(ExportField.class).stream()
        .filter(ExportField::required)
        .allMatch(field -> columns.stream().anyMatch(column -> column.field() == field));
  }
}
