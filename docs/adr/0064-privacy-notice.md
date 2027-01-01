# 64. A privacy notice for the data of clients

Status: accepted, 2026-12-31. Builds on [ADR 0058](0058-client-and-admin-accounts.md),
[ADR 0059](0059-favorites-and-cart.md), [ADR 0061](0061-price-offers.md) and
[ADR 0063](0063-stripe-hosted-checkout.md).

## Context

The shop keeps personal data of clients: accounts, favorites, carts, offers and orders. The Mexican law for private
parties (LFPDPPP of 2025) asks for a privacy notice. Article 15 lists what it contains, and Article 16 asks for a short
version where data is collected electronically, with the place of the whole one. Google also asks for a link to one
before its sign-in is open to everybody.

## Decision

- The whole notice is at `/privacidad`, public, in Spanish and English. That address goes into Google's settings, so it
  never changes. The Spanish text is the one that counts for the law.
- The responsible's name, postal address and email are settings (`CYMBAL_PRIVACY_*`), because this repository is public
  and these are somebody's personal data. They become public through `GET /api/showroom/privacy`.
- Without all three there is no notice: visitors read that it isn't published yet, and no page links to it. Admins see
  the whole text as a draft, so that it can be reviewed first. Setting the three values publishes it.
- The short version stands in the form for a new account, open, and in the one for signing in, folded, since Google's
  button makes accounts there too.
- The text lives in `frontend/src/app/features/privacy/notice-text.ts`, whole, and not as phrases of the interface.

## The text follows the code

It says what the application does today. A change to any of these needs a change of the text and its date:

- what is kept about clients, and what deleting an account removes. Orders that are paid or under way stay without the
  account but with their contact and delivery details, and nothing deletes them by itself yet;
- who receives data: Railway, Resend, Stripe, parcel companies, Google and Meta;
- cookies: the session, the protection of forms, and the one of a found gift for 180 days. No advertising, no analytics;
- purposes. Advertising or a newsletter would need their own consent.

## Limits

This is a careful draft based on the text of the law, not legal advice. Somebody who knows the law should review it
before it is published. Requests about data arrive by email and are answered by hand.
