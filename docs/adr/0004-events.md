# 4. In-process events now, outbox with the first durable job

Status: accepted, 2026-12-24. The outbox now exists, see [ADR 0008](0008-media.md)

## Context

Business facts need to reach other modules. Some future work, such as image processing, must also
survive a restart. Nothing durable exists yet.

## Decision

Aggregates raise events; use cases publish them through a port that dispatches with Spring inside
the current transaction. The PostgreSQL transactional outbox is introduced in phase 5 together with
its first consumer. There is no message broker.

## Consequences

Today an event is lost if a listener fails after the commit, which is acceptable while no listener
does durable work. Any feature that needs a guaranteed reaction must add the outbox first.
