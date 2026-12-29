# 40. Profit, for each market by itself

Status: accepted, 2026-12-29. Builds on [ADR 0039](0039-sales-and-asked-prices.md).
Second step of [issue 84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

Cymbals are bought in several currencies and may be sold in Mexico or in the United States. The price a cymbal reaches in
one of them says nothing about the other, whatever the exchange rate. The setting called "your margin" was a markup.

## Decision

**A module of its own, `pricing`.** It uses `acquisition`, `sales`, `collection` and `currency` through their `api`.
`valuation` could not hold it, because `sales` already depends on it.

**A market has one currency**: Mexico MXN, United States USD. An asking price counts for the market of its currency.
Prices and sales are never converted. Only costs are, at the rate of the day they were paid, and the page shows rate and
date. A rate that the owner entered for a purchase is used too. Without a day the latest rate is used.

**The words mean one thing.** Gross profit is the price less the total cost. Margin is its part of the price, markup its
part of the cost. Net profit also takes off the costs of selling. The old setting is now "what you add to the cost".

**Unknown is never zero.** Without a known cost there is no profit. If shipping or taxes of a purchase, or a cost of
selling, are unknown, the page says that less may be left.

**Repairs and other expenses belong to the cymbal**, not to a purchase: they come later, in another currency, and also
for cymbals that were a gift.

**Usual costs of selling and targets are settings for each market, and start empty.** From them follows the lowest price
that reaches both targets, rounded up to a whole unit.

## Consequences

- Nothing here sets or changes a price. Suggesting one is the next step.
- A sale in a third currency is shown with its own figures, below no market.
- Expenses are not part of the total on the page of acquisitions, nor of the price suggested from the cost.
- A sale uses the costs that were entered for it, never the usual ones.
- All of it is only for the owner. The public shop doesn't know the module.
