# 48. A cymbal is registered with an approved selling price

Status: accepted, 2026-12-29. Changes [ADR 0045](0045-a-price-for-every-new-cymbal.md) and builds on
[ADR 0047](0047-used-prices-from-the-web.md). Continues
[issue 84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

The price was worked out after the registration, so it was a step of its own that could be forgotten. The owner wants to
see it in the draft of a scan, and wants no cymbal in the collection without a price that they approved.

## Decision

**One engine, two entry points.** A draft uses the same rules, evidence, searches and tables as a registered cymbal. Its
suggestions and the decision are kept under the id of the draft, and go to the cymbal with the registration.

**When.** As soon as the photos were read and name the model completely. Photos rarely tell the diameter, so often it
starts when the owner has typed it. Nobody has to press a button. Searches have a queue of their own, so they never
hold up the reading of photos.

**A model is searched for by its name**, because the catalog doesn't know that of a draft. Drafts and cymbals of one
model share a search for 30 days, with its date shown. Each has its own condition, suggestion and approval.

**The registration is where the rule is enforced.** `CymbalService` asks the port `SellingPrices`, which pricing
implements. In the same transaction it checks that a price was approved, and that it was for this model in this
condition. So it holds for scans, batches, forwarded emails and requests to the API alike. The pages check it too.

**A suggestion is no approval.** Accepting it, typing another price or rejecting it are separate from registering. When
nothing was found, the page says so, and the owner types a price.

**When an approval ends.** With another model, another grade or another number of defects, and when the owner has the
market searched again. What was approved before is shown. A search that ends by itself never touches an approved price,
and neither does a change of what the cymbal cost.

**Others' offers are a ceiling.** Version 4 of the rules: a price that comes from the owner's sales isn't above the
middle of three or more present offers. If those are higher than every sale, the page says so, and the sales decide.

## Consequences

- Every completely named scan starts a billed search if its model was not searched for lately, also when the draft is
  discarded later.
- `POST /api/cymbals` needs a `sellingPrice` in pesos.
- The approved price is the one for Mexico. It is not published anywhere. What was finally paid stays with the sale.
- Cymbals from before this rule may have no approved price. They still appear under "Prices to approve".
- The search returns what the provider finds on public pages. It can be nothing, and then only the owner knows.
