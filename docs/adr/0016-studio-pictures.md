# 16. Studio pictures: groundwork and first comparison

Status: accepted, 2026-12-24. [ADR 0017](0017-cut-out-service.md) decides how cymbals are cut out,
[ADR 0018](0018-finished-studio-pictures.md) where backgrounds come from. See also [issue 25](https://github.com/DanielFuzzy/fuzz-tienda/issues/25)

## Context

Photos of cymbals should look as if they came from one session in one studio, while the cymbal itself is
never changed. Making such pictures is slow, and the outbox did one thing at a time for the whole app.

## Decision

**A studio picture is its own `MediaAsset`** of the kind `STUDIO`, linked to its source by
`derived_from_id`. Its lossless PNG takes the place of the original, so the usual three versions are made
from it. A fourth variant would have changed what "ready" means for every picture. It can become the main
picture, but only when the owner chooses it. It can't be uploaded.

**`StudioPictures` in the `media` API** hands out the untouched original and takes the finished picture. The
caller chooses the new id, so repeating the call makes no second picture.

**Two queues in the outbox.** A handler that calls itself `slow` is served by a second worker. Everything
else, scanning included, no longer waits for it. Each queue still does one thing at a time, which limits
memory.

## What the comparison showed

Five photos of one cymbal, on a laptop's processor. They are screenshots, so this says little about real
camera files or other cymbals.

| Method | Whole views | Close-ups | Time per photo | Memory |
|---|---|---|---|---|
| ISNet | Good, keeps parts of the stand | Finds nothing | 2.6 s | 0.9 GB |
| BiRefNet, small version | Good, keeps the stand | Good | 17 s, far slower once memory ran out | 3.1 GB |

- An ellipse fitted to the outline matched the rim to about half a pixel. Cutting outside it removes the
  stand, and the hole was found as a dark spot near the centre.
- Both nicks survive. Where a stand arm touches the rim, no method separated them well. Such photos need
  the owner.
- Comparing pixels inside the mask is not enough. A mistake that trimmed the rim passed that check. The
  outline must be checked against the photo as well.
- A background made from one of the photos works for straight views and shows smears for angled ones.

Not tried: the large BiRefNet, which this laptop has no room for, SAM 2, and paid services, which need an
account.

## Consequences

Nothing uses the new kind yet, and the interface doesn't show it. The model needs about six times the
memory given to Java, so it can't run inside the application.
