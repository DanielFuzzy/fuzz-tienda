# 32. The owner switches between pesos and dollars

Status: accepted, 2026-12-27. The switch is joined with the language in
[ADR 0033](0033-one-switch-for-language-and-currency.md). Changes parts of [ADR 0009](0009-acquisitions-and-currencies.md) and
[ADR 0030](0030-pesos-and-spanish-first.md)

## Context

Visitors of the shop can switch between pesos and dollars. The owner wants the same switch on every page of the
application. There, purchases and estimates were already converted into a reporting currency, chosen on one page.

## Decision

**The switch sets the reporting currency.** There is no second setting. It is kept on the server, so it is the same on
every device. Other currencies can still be chosen on the page of the purchases.

**Pesos until something is chosen.** Before, nothing was converted until then. What had been chosen stays.

**The chosen currency comes first,** with "≈" when it was converted, and the original stands below it. Forms and what a
purchase consists of stay in the original currency. Sums say "≈" when something in them was converted.

**Purchases and estimates use the rate of their own day, asking prices the one of today,** as in the shop. `CurrentRates`
in the `currency` module now serves both.

## Consequences

- The first switch to a currency looks up the rates in the background. After that, conversions are there already, also
  those with a rate that the owner has typed.
- A listing that is being written isn't loaded again when the currency changes, so nothing typed is lost.
