# 30. Pesos and Spanish first

Status: accepted, 2026-12-27. [ADR 0032](0032-one-currency-for-the-owner.md) adds the switch for the owner. Extends [ADR 0009](0009-acquisitions-and-currencies.md),
[ADR 0015](0015-two-languages.md) and [ADR 0026](0026-a-shop-window-for-the-two-cases.md)

## Context

The shop is in Mexico. The owner wants Spanish and Mexican pesos for everybody who hasn't chosen, a switch for the
currency like the one for the language, and the Mexican flag for Spanish.

## Decision

**Spanish first, everywhere.** The language of the browser no longer matters. Numbers and dates are written as in Mexico
(`$1,234.50 MXN`).

**Pesos or dollars.** Visitors switch between them in the header, and the browser remembers it. The buttons also show the
code, as the same two flags stand for the languages.

**A converted price says so.** The price is what the owner has approved, in the currency that they chose. In another one
it starts with "≈", has no cents, and the page of the cymbal also shows the original and the day of the exchange rate.
Nothing converted is stored.

**The server converts,** with the published rates that purchases already use. `LatestRates` keeps them in memory for an
hour. Visitors wait two seconds at most. Without a rate from the last ten days, the price is shown as it was set.

## Consequences

- Prices that were set in different currencies can now be sorted and filtered together.
- Price limits are dropped when the currency changes. A link with limits in the other currency still works.
- The rest of the application keeps every amount in its own currency. Only an asking price starts with pesos when
  nothing else suggests a currency.
