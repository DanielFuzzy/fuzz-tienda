# 33. One switch for language and currency

Status: accepted, 2026-12-27. Changes parts of [ADR 0030](0030-pesos-and-spanish-first.md) and
[ADR 0032](0032-one-currency-for-the-owner.md)

## Context

The header had two switches with the same two flags beside each other, one for the language and one for the currency.
The owner wants a single one.

## Decision

**A flag stands for both.** Mexico is Spanish and pesos, the United States are English and dollars. This applies to the
shop and to the owner's pages. The sign-in page shows no amounts and keeps the flags for the language alone.

**In the shop, the currency follows from the language** and isn't stored anymore.

**For the owner, a click sets both:** the language of this browser, and the reporting currency on the server. Opening a
page never changes the currency, because another device may use the other language. When the two don't belong together,
neither flag is marked, and one click puts that right.

## Consequences

- Visitors can't combine Spanish with dollars or English with pesos anymore. The page of a cymbal still shows the price
  as it was set.
- The owner still can, by choosing a currency on the page of the purchases.
