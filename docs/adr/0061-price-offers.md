# 61. Clients propose a price for used cymbals

Status: accepted, 2026-12-31. Builds on [ADR 0058](0058-client-and-admin-accounts.md),
[ADR 0059](0059-favorites-and-cart.md) and [ADR 0060](0060-emails-of-the-shop.md).

## Context

The cymbals are used, and people who buy used gear expect to haggle a little. Until now the only way was to write
on WhatsApp or Messenger. The owner wants to try offers in the shop itself, without being sure yet that it works
well, so it has to be easy to switch off again.

## Decision

- A new module `bargaining` keeps **offers**: a client proposes a price for one cymbal that can be bought right now,
  and admins **accept** it, **decline** it or **propose a price of their own**, which the client takes or turns down.
  The name of the cymbal and the price asked are kept as they were, so the history stays readable.
- **Off at first.** Admins switch it on for the whole shop on the page **Offers**, and **fix the price** of single
  cymbals there, which then take no new offers. Offers that wait stay as they are.
- **Rules**, chosen to keep it calm for both sides:
  - Only below the price asked, and from the **lowest share** that admins set, **70 %** at first, rounded up to whole
    pesos. Offers are whole numbers, in the currency of the price.
  - **One open offer** of a client per cymbal, **three offers** per cymbal in all, and at most **ten** waiting at once.
  - The shop has **three days** to answer, the client three days to take the shop's price. Then it **expires**.
  - An agreed price **holds for seven days**, and a cymbal has only one agreed price at a time. Accepting checks that
    the cymbal can still be bought.
  - A client may write a message of up to 500 characters, and the shop one with its answer.
- `showroom.api.ShopWindow` says whether a cymbal can be bought and for how much, the same price that visitors see.
  `access.api.AccountDirectory` names the client and the admins. A deleted account takes its offers along.
- **Emails** through `email`, from the sender of the orders: a new offer and a price that the client took go to the
  shop's inbox, or else to every admin; accepted, declined and a price of the shop's own go to the client. They stay
  off until emails go out, like all others, and admins see them on the page **Emails**.
- Visitors see the button too. A tap takes them to sign in, and back to the cymbal. Clients follow their offers under
  **My offers**.
- **Nothing is paid here.** `bargaining.api.AgreedPrices` gives the agreed price of a client for a cymbal to the
  checkout of [ADR 0063](0063-stripe-hosted-checkout.md). Without it, the shop and the client settle payment and
  delivery themselves.
- Time runs out when offers are read or changed, not on a schedule, so no email says that an offer expired.

## Consequences

- Turning it off hides the button at once; whatever was agreed still holds until it runs out.
- The checkout charges the agreed price instead of the price asked, and closes the offer once it is paid.
