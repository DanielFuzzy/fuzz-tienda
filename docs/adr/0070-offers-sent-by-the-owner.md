# 70. The owner sends each offer, and the vault helps and takes note

Status: accepted, 2027-01-02. Builds on [ADR 0055](0055-gear-scout.md), [ADR 0057](0057-what-is-a-good-deal.md) and
[ADR 0066](0066-delivered-in-mexico.md)

## Context

The owner wants to offer less than the asking price for a cymbal on eBay, often 50 US dollars, because up to that value
a cymbal of the United States or Canada pays no Mexican import tax and a lower fee at Estafeta.

eBay's pages and search results, read on 2027-01-02 (our reading, not legal advice): the old `PlaceOffer` call takes no
new applications, and the Offer API is a limited release for bids in auctions. Its terms are reported to forbid, since
February 2026, buying by automated means without a person reviewing each order. An accepted offer normally commits the
buyer to buy.

## Decision

**The vault never sends an offer.** For a find whose seller takes offers it suggests an amount, shows what the cymbal
would cost delivered and leave at that price, copies the amount and opens the listing. The owner sends the offer there.

**The suggested amount** is the value up to which there is no import tax, when that is at least half of the asking
price. Otherwise it is 80 % of the asking price. The owner can type any amount below the asking price.

**The cost at that price** comes from `GET /api/marketwatch/opportunities/{id}/quote?price=`, with the same rules,
corrections and shipping as the find itself. It is shown only while the content of eBay may be shown, and not stored.

**What was sent is the owner's own note**, in `marketwatch.proposal`: amount, currency, when, and whether it waits, was
accepted or was not. The latest one counts, and every step stays in the history of decisions. It is kept when the
content of eBay is removed. The vault can't know the answer, so the owner notes that too.

After an accepted offer, following the purchase starts from the cost at the agreed price.

## Consequences

- One press more than a button that does everything, and a person decides on each offer.
- An offer that ran out stays as waiting until the owner says so.
- A counteroffer of the seller is noted as not accepted, and then as a new offer.
