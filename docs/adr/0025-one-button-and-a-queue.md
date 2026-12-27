# 25. One button, and a queue of cymbals to approve

Status: accepted, 2026-12-26. Continues [ADR 0013](0013-scan-a-cymbal.md). Replaces the pages of
[ADR 0024](0024-several-cymbals-at-once.md); its batches and plans stay.

## Context

There were four ways to register a cymbal, and the one for several asked the owner to sort photos, start the
reading, fill in a form for each cymbal, and review everything again. The owner wants a single button, and to do
nothing but say "right" or "wrong" for each cymbal, without waiting until the last one has been read.

## Decision

**One button, "Scan cymbals".** It takes photos of one cymbal or of many. Every scan is a batch, also with a single
photo. A cymbal can't be registered in the interface without a photo, and a draft can't be confirmed without one.

**The scan needs no further click.** When the photos are prepared, the AI groups them, the groups are taken over at
once (`PhotoBatch.accept`), and each cymbal is read. This goes on when the page is closed. What was a confirmation of
the groups is now part of approving each cymbal, whose photos are shown with it. Photos that the AI could not assign
stay with the batch, in plain sight, until the owner has decided about them.

**Several are read side by side.** The outbox has three queues now: quick work, heavy work of this computer, and work
that waits for somebody else. The last one has four workers. That covers the AI, so it doesn't hold up pictures either.

**A cymbal is approved exactly as shown.** `Approval` carries the ids of the suggestions on the screen, and what the
owner typed. If the suggestions have changed since, it is refused. The server builds the record from its own
suggestions, finds or creates the model, and registers the cymbal in one transaction. Repeating it does nothing.

**Nothing is invented to make it complete.** Brand, line, name, type and diameter have to be there. What the photos
don't tell is an empty field, and "Approve" waits for it. A weight that was read counts as an estimate until the
owner says that it was weighed. If photos disagree, both values are shown.

**A note instead of a form.** "Adjust with a note" sends the cymbal back with the owner's words, and the queue goes
on. The note is stored and added to earlier ones, and the AI gets it with its own earlier suggestions. It is told
that the owner is right about the cymbal. Its answer has to be approved like any other.

**The places are calculated once more at the end.** Registered cymbals keep their planned place, so approving them
one by one would find places one by one. When the last one is approved and none has been put away, the whole plan is
calculated again.

**The cases are the home page.** Looking into them, adding cymbals and scanning a label is most of what the owner
does, so the page of the cases is at `/`, with a button for each kind of scan. The menu shows Home, Collection and On
their way, which counts what was bought and has not arrived, and keeps the rest, the dashboard included, behind three
dots. `/storage` leads to `/` and keeps the chosen column, because bookmarks point there. The home page also says when
a scan, an emailed draft or a plan is unfinished.

## Consequences

- Clearly read cymbals take one tap each. The complete form is still there, one link away on each card.
- Condition and damage are suggested and only recorded because the owner approves them. Each can be left out.
- Without an API key the owner sorts the photos and fills in the same cards. Notes need the AI.
- Receipts are added in the complete form or on the page of the cymbal. Photos of a scan can be shown to visitors.
- A forwarded email needs a photo before its cymbal can be registered. A screenshot of the offer is enough.
- Each note costs one more request to the AI provider.
