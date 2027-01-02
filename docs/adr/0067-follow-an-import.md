# 67. A purchase is followed through Laredo by steps that the owner confirms

Status: accepted, 2027-01-02. Builds on [ADR 0066](0066-delivered-in-mexico.md) and [ADR 0055](0055-gear-scout.md).
Issues [#138](https://github.com/DanielFuzzy/fuzz-tienda/issues/138),
[#43](https://github.com/DanielFuzzy/fuzz-tienda/issues/43)

## Context

Gear Scout says what a cymbal costs delivered in Mexico, and then lost sight of it: "I bought it" only marked the find.
After that come some weeks with a seller, a carrier, Estafeta and customs, a second payment, and deadlines that
can cost the package. [The process](../estafeta-members.md#after-buying-step-by-step) is known from Estafeta's public
pages. The owner has not been through it with this app yet.

`acquisition` can't follow it. An acquisition belongs to a cymbal of the vault, and here the cymbal is registered last,
when its photos can be taken and its real cost is known.

## Decision

**A module of its own, `imports`, with one aggregate, `ImportJourney`.** It has eight steps in a fixed order: bought,
sent, in Laredo, charged, paid, in Mexico, delivered, registered. Each has a day. None can be left out, and the last one
can be taken back with what was entered for it.

- From the step follows whose turn it is. Only the owner's turn counts as something to do on the home page.
- A missing receipt is not a step, since mostly none is asked for. While it is missing nothing goes on.
- Storage is free for 15 days and a package counts as abandoned after 30. The day of arrival counts as the first, the
  careful reading of the terms.

**The quote and what was paid stay side by side.** The quote is kept as it was on the day of the purchase and never
changes. What was paid is entered by the owner. An amount that is not known is empty, never zero, and no total is called
complete while one is missing. This is how the quote gets checked against real charges.

**The last step records the acquisition.** It goes through `AcquisitionRecording` in the same transaction: source eBay,
in US dollars, with the price, the shipping, and one amount for taxes and fees whose parts are in the note. A cymbal that
has a purchase already is only linked, so that no cost counts twice. Registering needs a complete cost.

**Gear Scout is told through `marketwatch.api.FindPurchases`.** Starting from a find marks it as purchased in the same
transaction. One find is followed once. The name is typed by the owner, because the title is content of eBay that has to
go after some days (ADR 0057).

**Nothing acts on its own.** The app doesn't pay, doesn't write to anybody and doesn't sign in at Estafeta or eBay. It
has texts to copy and opens the owner's own pages. Estafeta's page is opened from a fixed address and not from an email.

## Later

Once some purchases went through by hand and the steps proved right:

- Emails that the owner forwards can propose the next step with its amounts. That needs the mailbox of
  [#35](https://github.com/DanielFuzzy/fuzz-tienda/issues/35) and real emails of Estafeta, whose form is not known.
- Carriers can say when the parcel reaches Laredo. That needs an account with each.
- The payment stays with the owner.

## Consequences

- The steps describe Estafeta Members. Another importer would need other ones.
- Purchases of several cymbals in one package are one journey and can only be registered with one cymbal
  ([#50](https://github.com/DanielFuzzy/fuzz-tienda/issues/50)).
