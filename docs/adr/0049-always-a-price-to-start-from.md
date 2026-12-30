# 49. Always a price to start from

Status: accepted, 2026-12-29. Changes the rule on enough evidence of [ADR 0042](0042-suggested-prices.md) and builds on
[ADR 0048](0048-an-approved-price-before-registration.md)

## Context

A cymbal is only registered with an approved price, but for most models the search found fewer than three used ones in
Mexico, and then there was no suggestion at all. The owner asked for a price in every case: from related cymbals, or
from the price of a new one at 70%, the usual loss of value of a used cymbal.

## Decision

**Enough evidence works as before:** two sales, or three prices. Otherwise the first of these that exists gives the price:

1. The one or two prices of this model
2. A part of what a new one of this model costs
3. An older sale of this model
4. Similar used cymbals
5. A part of what a similar new one costs
6. The same model, and then similar ones, in a very different condition
7. The owner's sales of other models of this type that differ by an inch at most, first of the same maker

**The certainty is then always low**, and the page says which of them it was. In the evidence, a new cymbal is shown with
its full price and the percentage. This is version 5 of the rules.

**The part is a setting of each market**, 70% unless the owner changes it. It is the owner's rule, not a finding.

**A second search looks for new cymbals** when the first finds fewer than three used ones and no new one of the model.
Each can fail without the other. Prices in other currencies are still left out, never converted.

**Searches are repeated sooner.** One that found nothing counts for a day instead of 30, and those from before this
version don't count.

## Consequences

- A model without used offers costs two searches.
- The percentage ignores the condition. For a worn or damaged cymbal the price is too high, and the owner has to lower it.
- If neither search finds a price and no related cymbal was ever sold, there is still none, and the owner types it. An
  invented number would look like a finding.
