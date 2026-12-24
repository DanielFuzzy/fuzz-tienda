# 11. Valuation

Status: accepted, 2026-12-24

## Context

The owner wants to know what the collection might be worth, how that changes, and how it compares with
what was paid. No source of market prices has been chosen.

## Decision

**Three different figures.** What was paid belongs to the acquisition. What a cymbal might be worth is
a valuation. What a sale brought in is neither, and is not recorded yet. The interface always calls a
valuation an estimate.

**History.** A valuation has an amount in its own currency, a date, a method, a confidence, notes and
the comparable listings it is based on. It is never edited: a new opinion is a new valuation. One made
by mistake can be removed, and stays in the database. The latest date counts, whatever was entered
last.

**Listings** are evidence. Each one says whether the price was asked or really paid.

**Suggesting an amount** is behind the port `MarketEstimator`. The first implementation takes the
middle of the listings the owner entered, converted at the rate of the day each was seen, and says how
many are asking prices and how many it had to leave out. It saves nothing. A market data service or AI
can become another implementation, see [issue 15](https://github.com/DanielFuzzy/fuzz-tienda/issues/15).

**Reporting currency.** As with acquisitions, conversions are kept beside the estimate, one per
currency, at the rate of the day of the estimate, and are made in the background. There is no rate by
hand, because the owner can enter the estimate in the reporting currency instead.

**Comparison.** The difference between paid and estimated covers only cymbals with both figures. The
totals say how many cymbals they cover. Archived cymbals keep their history, but don't count.

## Consequences

Conversions work much like those of acquisitions, and the small repetition is accepted, because the
rules differ: an acquisition can change and accepts a rate by hand.

The difference compares amounts converted on different days, so it includes changes of exchange rates.
