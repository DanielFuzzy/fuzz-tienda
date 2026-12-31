# 59. Favorites and a cart for clients

Status: accepted, 2026-12-31. Builds on [ADR 0058](0058-client-and-admin-accounts.md).

## Context

With accounts of their own, clients should be able to keep cymbals they like and collect the ones they mean to buy.
Paying online is a later step; for now the cart only collects.

## Decision

- A new module `shopping` keeps **two lists for every account: favorites and the cart**, in `shopping.entry`. Each
  cymbal is one of a kind, so it is in a list once or not at all, without amounts. Adding twice changes nothing.
- **Only ids are kept**: the account and the cymbal, with the moment it was added. What a cymbal looks like, its
  price and whether it can still be bought come from `/api/showroom/cymbals` each time, so the lists can never show
  what is no longer public. A cymbal that has left the cases stays in a list as "no longer on show" until it is taken
  out.
- Any cymbal on show can be a favorite. Only what can be bought gets the button for the cart; the cart counts only
  what can still be bought towards its total, and adds up only within one currency.
- The addresses are `/api/me/favorites` and `/api/me/cart`, with `PUT` and `DELETE` on `/{cymbalId}`. They are below
  `/api/me`, so every account may use them and nobody sees anybody else's. A list holds at most 200 favorites or 50
  cymbals in the cart, so that it can't be used to fill the database.
- `access` tells which account a request belongs to through `access.api.SignedInAccounts`, and publishes
  `access.api.AccountDeleted` in the transaction that deletes an account. `shopping` then forgets both lists.
- **Visitors** see the heart and the cart button too. A tap takes them to sign in, with the reason on that page, and
  what they tapped is added once they are back. Only that one tap is kept in the browser, for the tab.
- **Checkout does nothing yet.** Its button says that paying online is coming, and the cart stays as it is.

## Consequences

- Payments can start from the cart later without changing how it is kept.
- The owner can't see what clients keep. Showing which cymbals are wanted most would be a separate decision.
