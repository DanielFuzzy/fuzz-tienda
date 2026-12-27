# 28. One mixed case for visitors

Status: accepted, 2026-12-26. Changes [ADR 0026](0026-a-shop-window-for-the-two-cases.md) and
[ADR 0027](0027-gifts-to-find-in-the-cases.md): one display case instead of two

## Context

Visitors saw two display cases, sorted by size. The owner found that harder than necessary: one had to know the size
before opening the right case. What visitors had searched for was also lost when the page was loaded again.

## Decision

**One case with everything.** What stands in either of the two real cases is shown in one display case with eight
columns. The server still tells only which cymbals, never where.

**Mixed at first.** Each visit has a random number, from which the browser derives the order. So the case looks the same
while somebody walks around, and different the next time.

**One row of buttons sorts it:** mixed, size, price, brand, type, available, new. They sort the grid as well. For size
and price, a second press turns the direction. Sorted, cymbals that belong together share a column, and the column is
named after them. Filters still turn cymbals into shadows, and nothing moves.

**The tab remembers.** Search, filters, order and whether the case is open are kept in the `sessionStorage` of the
browser. The address says the same and wins, so that links can be shared. Nothing of it is sent to the server.

**Closing starts over.** The lid comes down, and then the search, the order and the mix are gone, and the first page is
back.

## Consequences

- A link to a column shows other cymbals to somebody else while the case is mixed. A link to a cymbal always works.
- Gifts have a column, but no longer a choice of case. The database keeps the number of the case, which means nothing
  now. Gifts for the second case lie in the same column of the only one.
- With many cymbals the columns get full. From about a hundred on, filters or the grid are the easier way.
