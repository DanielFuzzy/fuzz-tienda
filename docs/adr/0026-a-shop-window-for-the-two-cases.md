# 26. A shop window for the two cases

Status: accepted, 2026-12-26. Partly replaced by [ADR 0028](0028-one-mixed-case.md): visitors see one case. Changes [ADR 0023](0023-looking-into-a-column-and-the-public-collection.md): who is in
the public collection, how visitors browse it, and how they get in touch

## Context

The public pages showed every registered cymbal, by brand. The owner wants clients to find what is really there, in
two ways: by searching, or by opening the cases. They must not learn where in the cases a cymbal stands.

## Decision

**Standing in a case makes a cymbal public.** `storage` publishes `StoredCymbalPresence`, the ids of the cymbals with a
confirmed place in the two drawers, and nothing else. Planned places, other storage units, cymbals that were taken out
and parcels don't count. Nobody approves cymbals one by one. What is taken out is gone at the next request, with its
pictures, although a browser may keep a picture for ten minutes.

**Sales only decide the label.** For sale, reserved, not for sale, or sold but still in the case. A cymbal that is
offered before it arrives is on Facebook, but no longer here. If the owner has put a cymbal into a case and forgot to
record its arrival, the case counts.

**The cases of the shop are set up by the browser.** `arrange` sorts the public list by size and brand into two cases
with eight columns. It gets no drawer, column or order from the server, so nothing about them can leak. The arrangement
is made from the whole collection: filters turn cymbals into shadows, but nothing moves. The page says that the
cymbals are not stored like this.

**Visitors open the cases themselves.** Both are closed at first, on the first page and in the catalog. A tap releases
the latches and lifts the lid, and then the sizes can be chosen. What is open stays open until the page is loaded
again. Whoever searches, filters or follows a link into a case finds it open. The movement is plain CSS: a flat lid
that turns in space and ends exactly where the photo of the open case shows it. Its inside is cut out of that photo,
its outside is drawn to match, because there is no photo of the closed case. Without movement for those who asked
their device for less of it.

**The list is small, so the browser searches.** All cymbals come at once, some hundred of them, with small pictures
that load when they come into sight. The counts on the filters follow the other filters. The address contains the
whole search, for sharing and for the back button. Dates are not public, only the order in which cymbals joined.

**Currencies are never mixed.** A price filter applies to one currency. Sorting keeps currencies apart. Nothing is
converted. Without an approved price, visitors are invited to ask for it.

**Brands are written, not drawn.** Their logos belong to the manufacturers, and there are none that we may use.

**Two buttons to write to the shop.** `CYMBAL_CONTACT_WHATSAPP` and `CYMBAL_CONTACT_MESSENGER` are public and optional.
Without them, or when they can't be right, the buttons stay away. The message names the cymbal and links to it.
WhatsApp puts it into the chat. Meta documents the same for Messenger, but not reliably what happens in an existing
chat, so the page also offers to copy it. The application sends nothing.

**The shop speaks Spanish** until a visitor chooses English.

## Consequences

- Putting a cymbal away publishes it, whether or not the owner thought of visitors. There is no switch to hide one.
- An approved listing of a cymbal that is not in a case has no public page.
- Requests are not limited in number. Pictures may be kept by browsers and by a cache in front of the application. If
  somebody floods the shop, a limit belongs into that cache or into the proxy.
- A new cymbal can move others to a neighbouring column. Links to a cymbal keep working.
