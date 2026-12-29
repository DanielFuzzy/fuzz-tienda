# 38. What was asked, and what was paid

Status: accepted, 2026-12-28. Adds to [ADR 0011](0011-valuation.md) and [ADR 0019](0019-selling-with-zaplister.md).
First step of [issue 84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

"Sold" was a state without an amount, and changing an asking price overwrote the earlier one. Nothing could be learned
from the owner's own business.

## Decision

**A sale belongs to the cymbal.** Many are sold by message or in person, without a listing. It has a day, a price, a
currency and the costs of selling. A cost that is empty is unknown, which is never taken for zero.

**The asking price is never taken for the sale price.** The form starts empty. Reporting "sold" without knowing the
amount stays possible, and the page then says that it is missing.

**Recording a sale ends the listing**, whether or not it was ever published. A draft is withdrawn instead, because
nobody was asked for that price. The cymbal is archived separately, when it has left.

**Every asking price is kept**, with its day, and whether the owner approved it or only wrote it into a draft.
The price of a published listing can now follow a change that the owner made on the marketplace.

## Consequences

- Prices that were overwritten before this change are lost. The history starts with the present ones.
- A correction replaces what was entered. A removed sale stays in the database, but counts nowhere.
- Amounts are shown in the currency of the sale. Converting them at the rate of their day, and profit, margin and
  markup, come with the next step.
- Ending a listing in the vault changes nothing on Facebook.
