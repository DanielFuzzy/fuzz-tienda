package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.UUID;

/** A search the owner keeps, independent of where it runs. Archived, never deleted. */
public record SearchDefinition(
    UUID id,
    String name,
    String notes,
    Priority priority,
    SearchCriteria criteria,
    Instant archivedAt,
    Instant createdAt,
    Instant updatedAt,
    long version) {

  public SearchDefinition {
    name = Text.required(name, "Name", 120);
    notes = Text.optional(notes, "Notes", 2000);
    if (priority == null) {
      priority = Priority.NORMAL;
    }
    if (criteria == null) {
      throw new RuleViolationException("scout_criteria_required", "Describe what to look for");
    }
  }

  public static SearchDefinition create(
      String name, String notes, Priority priority, SearchCriteria criteria, Instant now) {
    return new SearchDefinition(
        UUID.randomUUID(), name, notes, priority, criteria, null, now, now, 0);
  }

  public boolean archived() {
    return archivedAt != null;
  }

  public SearchDefinition edit(
      String newName,
      String newNotes,
      Priority newPriority,
      SearchCriteria newCriteria,
      Instant now) {
    if (archived()) {
      throw new ConflictException("scout_search_archived", "Restore the search first");
    }
    return new SearchDefinition(
        id, newName, newNotes, newPriority, newCriteria, null, createdAt, now, version);
  }

  /** A new search with the same criteria. */
  public SearchDefinition copy(Instant now) {
    String copied = Text.shortened(name + " (copy)", 120);
    return create(copied, notes, priority, criteria, now);
  }

  public SearchDefinition archive(Instant now) {
    return new SearchDefinition(
        id,
        name,
        notes,
        priority,
        criteria,
        archived() ? archivedAt : now,
        createdAt,
        now,
        version);
  }

  public SearchDefinition restore(Instant now) {
    return new SearchDefinition(id, name, notes, priority, criteria, null, createdAt, now, version);
  }
}
