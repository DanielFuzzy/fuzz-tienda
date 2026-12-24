# 2. Enforced module boundaries

Status: accepted, 2026-12-24

## Context

Boundaries that exist only in documentation erode quickly.

## Decision

ArchUnit tests fail the build when a module uses another one outside its `api` package, when the
domain depends on a framework, or when modules form a cycle. Each context owns a PostgreSQL schema
and no foreign key crosses schemas. JPA entities are separate from domain classes.

## Consequences

Mapping code is written by hand. References across contexts are plain UUIDs, so their integrity is
the responsibility of the application.
