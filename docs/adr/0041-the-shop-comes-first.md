# 41. The shop comes first

Status: accepted, 2026-12-29. Adds to [ADR 0026](0026-a-shop-window-for-the-two-cases.md)

## Context

Whoever typed the address of the shop saw a page to sign in. The shop itself was at `/explore`, an English word for
visitors who mostly read Spanish.

## Decision

**The shop is at `/catalogo`**, the case with its cymbals at `/catalogo/platillos`, and each cymbal at `/catalogo/<id>`.

**The bare address always leads to the shop**, also for the owner. The cases of the owner are at `/storage`, where they
had been before they became the home page. Signing in leads there. Links to a drawer at the bare address still work.

**The earlier addresses stay valid.** Visitors have sent them in messages. They lead to the new ones and keep the search.

## Consequences

- The owner reaches the cases from the shop with one tap, or at `/storage`, which is the address to keep as a bookmark.
- The private catalog of manufacturers and models stays at `/catalog`. Only one letter tells the two apart.
