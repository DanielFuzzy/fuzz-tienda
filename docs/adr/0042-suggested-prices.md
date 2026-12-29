# 42. Prices are suggested by rules, and decided by the owner

Status: accepted, 2026-12-29. Builds on [ADR 0040](0040-profit-in-each-market.md).
Third step of [issue 84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

The owner wants to approve a price instead of working it out. There are few sales yet, so a suggestion has to say what it
is based on, and has to be able to say that it doesn't know.

## Decision

**Rules calculate the price, not an AI.** The same evidence always gives the same price. The rules have a version, which
is kept with every suggestion.

**Evidence** is what is known about the same model in one market: the owner's sales, prices the owner enters, and the
listings of earlier valuations. A price in another currency belongs to another market and is left out, never converted.

| Rule | Version 1 |
|---|---|
| Enough | Two sales, or three prices in total. Otherwise there is no price |
| Sales and asking prices | With two sales, asking prices no longer count |
| Condition | At most one grade away from that of the cymbal. Unknown conditions count |
| Age | At most two years |
| Price | The middle one. The range leaves out the outer quarters once there are four prices |
| Stock | If another one of the model is for sale: halfway between the middle and the low end |
| Time | Published for 60 days at this price or less: not raised, but never below the range |
| Certainty | Good: four sales of known condition. Fair: two. Damage or no assessment lowers it |

These numbers are judgements, not findings. They are to be compared with real sales in a later step.

**Damage takes nothing off.** No evidence says how much it should, so the page says that instead of a made-up discount.

**What the owner needs doesn't raise the price.** A price below the cost or the target is pointed out.

**A suggestion is never edited**, and keeps its evidence. The decision (accepted, changed, rejected) is stored apart, once.

**No listing changes by itself.** An empty price is filled in on the page of the listing, and is only saved by the owner.
A price that is there stays.

## Consequences

- With little evidence there is often no price. That is intended.
- A cymbal that was sold counts with its last assessment, which may be from after the sale.
- Entered prices are trusted: the vault doesn't open their links.
- Finding prices automatically is a later step and only adds evidence.
