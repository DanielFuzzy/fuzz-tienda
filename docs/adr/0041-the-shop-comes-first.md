# 41. The shop comes first

Status: accepted, 2026-12-29. Adds to [ADR 0026](0026-a-shop-window-for-the-two-cases.md)

## Context

Whoever typed the address of the shop saw a page to sign in. The shop itself was at `/explore`, an English word for
visitors who mostly read Spanish.

## Decision

**The shop is at `/catalogo`**, the case with its cymbals at `/catalogo/platillos`, and each cymbal at `/catalogo/<id>`.

**The bare address leads visitors to the shop and the owner to the cases.** Only the bare address does: links to
private pages, also to a column, still ask for the sign-in and lead back.

**The earlier addresses stay valid.** Visitors have sent them in messages. They lead to the new ones and keep the search.

## Consequences

- An owner who is signed out reaches the sign-in from the shop, or at `/login`.
- The private catalog of manufacturers and models stays at `/catalog`. Only one letter tells the two apart.
