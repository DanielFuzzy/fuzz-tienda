# 20. Purchases by forwarded email

Status: accepted, 2026-12-26. Continues [ADR 0010](0010-ai-ingestion.md)

## Context

eBay does not let the vault read its pages, and an order page needs a sign-in anyway. The email about a
purchase holds the same facts. The owner wants to use it without giving the vault access to a mailbox.

## Decision

**Forwarding instead of access.** The owner forwards single emails, or lets a filter in the mailbox do it. The
vault never sees any other email and needs no password.

**Resend receives them.** It gives an address without a domain of one's own, announces each email with a signed
request, and reports whether the sender is genuine. It sits behind the port `PurchaseMailbox`. All four settings
are optional; without them the channel is off and the interface says so.

**One public address.** `POST /api/mail/received` works without a session or CSRF token. A signature over the
exact content and a time limit of five minutes take their place, and are checked before anything is read. The
content is not trusted beyond the id of the email, which the vault then fetches itself.

**Approved senders only, and only with proof.** Anybody can write any address into "From", so the email must also
have passed DMARC at the receiving server. An entry is an address, or a domain such as `@ebay.com`: with a
filter, the email keeps the shop as its sender. Headers that claim to have forwarded something are not believed.
Ignored emails are listed with their sender and the reason, without subject or content.

**An email becomes a draft, never a cymbal.** It uses the existing review: text, pictures and PDF files are the
sources, the owner confirms. Pictures become photos and PDFs evidence.

**The analysis starts by itself.** This is the one exception to "only when the owner asks": setting up the
channel is the consent, and the page names who reads the emails. The answer is in the language of the last scan.

**The same order twice is pointed out, not merged.** An order can hold several cymbals, and a shipping email can
carry what the first one lacked. The number is found by simple patterns, so this works without AI.

**Nothing is loaded from the email.** Pictures that are only linked stay out. Loading them would tell the sender
when the email was read, and let an email choose which addresses the server visits.

## Consequences

- Forwarded emails pass through Resend, which keeps them for 30 days on the free plan, and their text and
  attachments go to the AI provider. eBay's emails often contain the postal address of the owner.
- The photo of the item is usually only linked in shop emails, so it has to be added by hand or attached.
- An address at a domain without DMARC can't be approved. The large mail providers have it.
- The free plan allows 100 emails a day. An attacker who learns the address could use them up, but can't create
  drafts.
- Tested against a stand-in and the published example of a signature, not yet with a real account.
