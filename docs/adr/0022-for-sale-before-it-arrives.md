# 22. For sale before it arrives

Status: accepted, 2026-12-26. Continues [ADR 0019](0019-selling-with-zaplister.md) and
[ADR 0020](0020-purchases-by-email.md)

## Context

The owner buys cymbals to sell them and does not want to wait for the parcel. Everything should be ready once a
cymbal is bought, buyers should know when it is expected, and little should be left to do when it arrives.

## Decision

**A delivery belongs to a purchase.** It has announced days, a carrier and a tracking number, and it is ordered,
sent or arrived. No delivery means that nobody follows the purchase, as with everything recorded before.

**Only the owner says that it has arrived.** Emails can change the days, the carrier and the tracking number, and
only after the owner has said which cymbal they are about. The same order number alone is not enough, because one
order can hold several cymbals.

**One confirmation, two results.** Registering a draft can write the listing in the same step. This is preset for
anything still on its way. The listing remains a draft: the owner sets the price and approves it, as before.

**The listing names days, not how many are left.** Nobody changes a published text every morning, so "in 5 days"
would be wrong by tomorrow. The vault counts the days, the listing says "between January 3 and January 7". That
line is recognised by its beginning, so it can be replaced or removed without touching the owner's own words.

**The vault notices when the text is out of date.** New days or the arrival lead to a notice and one button. An
approved listing then needs a new approval. A published one can only be changed on Facebook, so the button there
records that the owner has done it.

**The price is the cost plus the owner's margin.** It is a calculation and not an estimate of the market, and the
page says so. There is no preset margin. The earlier suggestion from the owner's own estimate stays.

**The arrival is one page.** Photos, weight, condition, listing, place and label. Each step reads from the existing
records whether it is done, so there is no second state to keep and the owner can stop anywhere. Photos and
assessments from before the arrival don't count, because they come from the seller.

## Consequences

- Photos in an early listing are the seller's. The page asks the owner to get permission and to replace them.
- Whether Facebook allows offering something that is still on its way could not be confirmed in its own rules.
- Days in an email are only read when an AI service is set up. Otherwise the owner types them.
- The tracking state is not fetched from carriers. The number links to those whose address is known.
- Publishing is unchanged: the vault makes a file, and the owner publishes.
