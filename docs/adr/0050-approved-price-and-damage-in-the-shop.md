# 50. The approved price and the damage are shown in the shop

Status: accepted, 2026-12-30. Changes [ADR 0026](0026-a-shop-window-for-the-two-cases.md) and
[ADR 0048](0048-an-approved-price-before-registration.md)

## Context

Every cymbal is registered with a selling price that the owner approved, but visitors only saw a price once a listing
existed, and otherwise were invited to ask for it. The damage that the owner approved in a scan, such as a worn logo,
stayed private, so buyers had to look for it in the photos. The owner wants both to be clear in the catálogo.

## Decision

**The approved price is public.** `pricing` publishes `ApprovedPrices`: what the owner approved for Mexico on the latest
suggestion of a cymbal. A newer suggestion that waits for a decision, or a rejection, hides it. The price of a listing
still wins, because it is what buyers pay. What is reserved or sold shows no price, as before. The availability is not
changed by it: without a listing, a cymbal is still "not for sale", now with its price.

**The damage of the latest assessment is public**, on the page of each cymbal: its kind and its description, in the
order the owner recorded it. Earlier assessments, their notes and the notes of the cymbal stay private. The list of the
shop doesn't carry it.

## Consequences

- Approving a price in a scan publishes it as soon as the cymbal stands in a case.
- A description of damage is read by buyers. It should only say what can be seen on the cymbal.
- Cymbals from before ADR 0048 without an approved price still invite visitors to ask for it.
