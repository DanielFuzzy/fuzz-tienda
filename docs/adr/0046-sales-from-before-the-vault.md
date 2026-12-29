# 46. Sales from before the vault support prices

Status: accepted, 2026-12-29. Builds on [ADR 0042](0042-suggested-prices.md) and
[ADR 0043](0043-older-sales-stand-in.md). Part of [issue 84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

The owner has a spreadsheet of cymbals sold before the vault. A suggested price needs sales of the same model, and
these are the best evidence there is. The names are written freely, days are written in two ways, and some can't be true.

## Decision

**The owner pastes the rows and approves each one.** Nothing is saved before that. The browser reads the rows by fixed
rules, without an AI, and says where it had to guess.

**What can't be true is left empty**, never corrected. An amount of zero counts as unknown. A day that can be read in
two ways follows the days around it, and is pointed out.

**A past sale is not a cymbal.** It isn't in the collection, the shop, the stock or the sales of the vault. It belongs to
a model of the catalog, which gets an entry if there is none, so cymbals of that model find it later.

**It counts like any other sale of the owner**, in the market of its currency. Approving one has the prices suggested
again that still wait for a decision.

**The same sale doesn't count twice.** A row that was saved is refused, and so is a sale with the same model, day and
amount as one that is recorded with its cymbal.

## Consequences

- Only cymbals. Drums, basses and stands are left out and listed as such.
- What was paid is kept, but isn't used yet. It is meant for judging a purchase.
- The catalog gets models the owner no longer has.
- A cymbal only finds the sales of exactly its model, so the owner has to name them alike.
