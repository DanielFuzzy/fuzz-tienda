# Architecture

CYMBAL VAULT is a modular monolith: one Spring Boot deployable and one PostgreSQL database, divided
into bounded contexts that could be extracted later. The Angular frontend talks to it over REST.

```
Browser ── Angular ── /api ── Spring Boot ── PostgreSQL
                               ├─ access       sign-in, session, CSRF
                               ├─ collection   manufacturers, models, cymbals, condition
                               └─ shared       kernel: events, errors, clock, API problems
```

## Bounded contexts

| Context | Package | Owns | State |
|---|---|---|---|
| Collection | `collection` | Manufacturer, CymbalModel, CymbalAsset, ConditionAssessment | Built |
| Identity and QR | `identity` | QrLabel, its origin, lifecycle and assignment | Planned |
| Storage | `storage` | StorageUnit, Stack, assignments, recommendations | Planned |
| Media | `media` | MediaAsset, variants, upload sessions, processing jobs | Planned |
| Acquisition | `acquisition` | Purchases, sellers, evidence, original currency | Planned |
| AI ingestion | `aiingestion` | Proposals, evidence, review and confirmation | Planned |
| Valuation | `valuation` | Dated estimates, realized sales | Planned |

Packages for planned contexts do not exist yet. Each arrives with its first working feature.
`access` is technical, not a business context.

## Inside a module

```
<module>/api             events and contracts other modules may use
<module>/domain          aggregates, value objects, repository ports; plain Java
<module>/application     use cases (commands) and query ports with their views
<module>/infrastructure  JPA and SQL adapters
<module>/presentation    REST controllers, request records, validation
```

`ArchitectureTest` enforces these rules for every module, including future ones:

- `domain` and `api` depend on nothing but Java and other `domain` or `api` types.
- `application` knows no adapter, web or persistence type. Spring's `@Service` and
  `@Transactional` are allowed there.
- `presentation` never reaches `infrastructure`.
- A module uses another one only through its `api` package, without cycles.

In the database each context owns a schema (`collection`, …). Foreign keys never cross schemas;
other contexts keep the plain UUID.

## The collection model

- **CymbalModel** is catalog information, such as "Paiste 2002 18-inch Crash". Manufacturer, line,
  name and diameter identify it.
- **CymbalAsset** is one physical cymbal with a permanent UUID. Weight, year, serial number and
  markings belong to it, not to the model. It is archived with a reason, never deleted.
- **ConditionAssessment** is a dated observation. The current condition is the most recent by
  assessment date. Neither the application nor the database allows changing one; a mistake is
  corrected with a new assessment.

## Reads, writes and errors

Commands load an aggregate through its repository port, apply a business method, save, and publish
the events it raised. Queries skip the aggregates: `CollectionQueries` runs SQL that returns
screen-shaped views. Both use the same tables.

Edits carry the version the owner was looking at, so a stale form gets a 409 and overwrites nothing.

Failures are RFC 9457 problem details with a stable `code`: 400 for malformed input (with `errors`
per field), 404 for a missing resource, 409 for conflicts and 422 for broken business rules.

## Events

Published today: `CymbalRegistered`, `CymbalDetailsUpdated`, `ConditionAssessed`, `CymbalArchived`
and `CymbalRestored`. They are dispatched in-process inside the transaction and have no subscriber
yet. The transactional outbox comes with the first durable job, see [ADR 0004](adr/0004-events.md).

## Frontend

`core` holds the shell, authentication and error wording; `features/<name>` holds each business
area; `shared` holds visual parts. Components are standalone and use signals; reads go through
`httpResource`, commands through `CollectionApi`, forms are reactive.

Discs are drawn to scale against a 24-inch reference ring, so sizes compare at a glance.
