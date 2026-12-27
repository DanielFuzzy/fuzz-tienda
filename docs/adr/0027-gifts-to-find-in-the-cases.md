# 27. Gifts to find in the display cases

Status: accepted, 2026-12-26. Continues [ADR 0026](0026-a-shop-window-for-the-two-cases.md), see
[issue 65](https://github.com/DanielFuzzy/fuzz-tienda/issues/65)

## Context

Now and then a visitor should find something small in a display case, such as a guitar pick, and get it with a
purchase. There are only so many pieces, they can be found for a limited time, and a promise must be true. There is
no checkout: visitors write to the shop on WhatsApp or Messenger.

## Decision

**A module of its own.** `gifts` counts picks and cloths, not cymbals, and knows nothing about storage. A gift lies
in one of the public display cases, in a column with a position, size and angle. The browser draws it there.

**Only decisions are stored.** Draft, active or paused. Planned, over and used up follow from the time and the claims,
so they can't be out of date. The numbers of reserved and delivered pieces are counted, never stored.

**The server decides, one visitor after another.** A find locks the row of the gift, counts, and only then holds a
piece. The page says "you found" after that answer and not before. If the last one is gone, it says so.

**Held, confirmed, delivered.** A found piece is held for some hours, 48 unless the owner changes it. The visitor gets
a code, which is added to the message about a cymbal. The owner confirms the claim when the visitor buys, and it no
longer expires. A held piece whose time is over simply no longer counts, so nothing has to clean up. The same visitor
can find it again if there is one, and the owner can still confirm it late.

**A random cookie knows the visitor.** It is set with the first find, not for looking, and is no session. The database
keeps its SHA-256 fingerprint. Addresses are neither used nor stored.

**One more public request.** `POST /api/showroom/gifts/*/discover`, with the usual protection against requests from other
websites. Everything below `/api/gifts` needs the sign-in. Visitors never learn how many there are.

**Nothing opens by itself.** The gift can be seen in the whole case. Looking into its column shows it large enough for
a finger, and picking it up asks the server.

## Consequences

- Somebody who deletes the cookie counts as a new visitor. At most ten claims a minute are accepted for each gift, and
  what is not confirmed comes back. That slows down abuse, but can't exclude it.
- One gift for each purchase is a rule that the page tells and the owner applies. The application knows no purchase.
- The name and text of a gift are not translated.
- Gifts are paused, never deleted.
