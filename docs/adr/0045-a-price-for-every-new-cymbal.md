# 45. A price is suggested for every new cymbal

Status: accepted, 2026-12-29. Builds on [ADR 0042](0042-suggested-prices.md).
Part of [issue 84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

A price was only suggested when the owner asked for it on the page of a cymbal. The owner wants it to be there after
registering one, and only to approve or change it.

## Decision

**Registering a cymbal has a price suggested for each market**, by the same rules and with the same evidence. The work
goes through the outbox in the transaction of the registration, so it never delays or prevents one.

**It follows what becomes known.** A new condition or purchase suggests again, until the owner has decided. A suggestion
that would say the same as the last one isn't stored.

**A decision is final for the automation.** After it, only the owner asks for another one.

**Approving stays with the owner.** Nothing is accepted, listed or published by itself. The prices that wait are shown
after a scan and on the page of the sales.

**Without enough evidence there is no price**, and the page says so after a scan.

## Consequences

- Cymbals registered before this get one when their condition or purchase changes, or when the owner asks.
- A sale or a market price that is entered later doesn't change a waiting suggestion. The owner can ask again.
- The certainty says how much evidence there is. How close suggestions come to real sales is still to be measured.
