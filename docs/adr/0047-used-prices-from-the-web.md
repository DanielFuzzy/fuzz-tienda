# 47. Used prices in Mexico are searched on the web

Status: accepted, 2026-12-29. Builds on [ADR 0042](0042-suggested-prices.md) and
[ADR 0045](0045-a-price-for-every-new-cymbal.md). Continues
[issue 15](https://github.com/DanielFuzzy/fuzz-tienda/issues/15) and
[issue 84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

Most cymbals have no sales in the vault, so they got no price. The owner wants one from the second-hand market in Mexico,
from offers in a similar condition.

## Decision

**The search only brings evidence.** The provider that reads the photos searches the web, and answers with offers: title,
link, price, condition. The fixed rules still work out the price, so nobody has to trust a number that an AI made up.

**When.** A cymbal without a price in Mexico has the market searched for its model by itself, at most every 30 days, or
one day after a failure. The owner can start a search at any time. Each search is billed by the provider.

**What is checked without the AI:** the page was among the results of the search, the price is in pesos, and the address
doesn't belong to another country. The vault doesn't open the pages.

**An offer is never a sale.** All are asking prices, or prices of new ones for comparison, because a page rarely proves a
sale. Two sales of the owner still outweigh them all.

**Condition.** An offer counts when its condition is at most one grade away, or unknown.

**Similar cymbals stand in** when there are fewer than three prices of the model: same type and size, same level. The
page says so. Version 3 of the rules adds this. Certainty is always low without two sales.

**The middle price is used, not the arithmetic mean**, because one absurd offer would shift a mean.

**The owner can remove what doesn't fit.** It stays removed in later searches.

## Consequences

- Used cymbals of an exact model are rare on the web in Mexico. Often there are only similar ones, or still no price.
- Pages behind a sign-in, such as most of Facebook Marketplace, are not found.
- Asking prices are often higher than what buyers pay. The page says so. Nothing is taken off, because nothing shows how
  much it should be.
- The names of model and size are sent to the provider. Nothing else is.
