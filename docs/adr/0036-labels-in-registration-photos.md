# 36. Labels in the photos of a new cymbal

Status: accepted, 2026-12-28. Adds to [ADR 0006](0006-qr-labels.md) and [ADR 0035](0035-scanning-from-label-to-place.md)

## Context

The owner puts a printed label on the back of a cymbal and photographs that side for the registration. Until now the
label had to be scanned again after the registration.

## Decision

**The server reads the codes, from the original picture, with ZXing.** It does so while it prepares the picture, before
anything is sorted or analyzed. This covers every way a photo can arrive, also by email. The browser would only see
what is uploaded there, and jsQR finds a single code in a picture. ZXing was already part of the application. A label
is small in a photo of a whole cymbal, so overlapping parts are searched as well as the whole. No AI is involved.

**The codes stay with the photo** (`media.asset.codes`), never with the batch. Which draft has which code follows from
where its photos are, so moving a photo moves its code. `identity.qr_label` remains the only record of which label a
cymbal has.

**The label is assigned in the transaction that registers the cymbal**, `IngestionService.confirm`, through
`identity.api.QrLabelling`. All modules share one database, so either everything is saved or nothing. The unique
indexes of the labels decide when two registrations want the same one.

**The owner decides whatever is not clear.** A code is used without a question only if it is the only one, nobody else
has it, and the photo certainly shows this cymbal. The analyst sorts the photos of a scan without asking, so a code in
a group of several photos that it was not sure about has to be confirmed. A label that is assigned, lost or retired is never used
silently. The server refuses a registration that says nothing about a code it knows of.

## Consequences

- A cymbal has one label, and so has a pair of hi-hats that is registered as one.
- If the analyst is sure about a wrong group, the label goes to the wrong cymbal unless the owner notices it. The card
  shows the photo with the code for that reason.
- Which side of the cymbal a photo shows is not known before the registration, so the photo is named instead.
- A failed search doesn't stop the picture or the registration. The owner can scan the label on the same card.
- Photos that were prepared before this change have not been searched.
- The size at which labels are read was measured with drawn pictures, not with photos of real labels.
