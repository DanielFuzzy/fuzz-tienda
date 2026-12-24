# 5. Cymbals are archived and condition history is append-only

Status: accepted, 2026-12-24

## Context

A cymbal has a permanent identity, and later contexts will refer to it. Condition observations are
evidence of how it changed.

## Decision

There is no way to delete a cymbal. It is archived with a reason, including "registered by
mistake", and can be restored. Assessments can only be added; database triggers reject updates and
deletes. Unused catalog entries can be deleted, those in use cannot.

## Consequences

Mistakes stay visible in the history. Truly erasing a record needs a deliberate database
intervention.
