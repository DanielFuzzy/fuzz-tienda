# 18. Finished studio pictures from the owner's own background

Status: accepted, 2026-12-25. Continues [ADR 0017](0017-cut-out-service.md). [ADR 0031](0031-background-library.md) replaces the
two fixed backgrounds and the fixed size

## Context

Accepted cut-outs need a background and a logo. Issue 25 planned to keep both as files in the repository. They
didn't exist yet, and changing them would have needed a developer.

## Decision

**The owner uploads the look in the app**: a straight background, an angled one, and the logo. For each
background the owner sets where a whole cymbal goes. Entries are never changed, only followed by newer ones,
and every picture records the ones it was made with. So pictures stay explainable without versioned profiles in
the repository.

**No generated backgrounds.** Real photos of the studio look right and are always the same.

**Plain arithmetic in Java makes the picture**, not libvips as planned. It is one class that can be read and
tested: the cymbal is shrunk evenly by averaging, and where the mask is solid, its pixels go into the picture
unchanged. A test compares every one of them. Pictures are at most 1200 pixels wide and never enlarged; a small
photo gives a smaller picture.

**Layout.** Whole cymbals get a soft shadow on the background. Close-ups keep their framing, and the straight
background is blurred and darkened behind them. The logo sits on a white panel in the lower right corner. If it
would touch a whole cymbal, no picture is made and the owner is told.

**The owner approves every finished picture.** Only then does it become one of the pictures of the cymbal. Making
it again adds another one and keeps the first.

## Consequences

The stand is part of the background and always behind the cymbal, without arms in front of the rim.

In close-ups the panel can cover metal, and a counter or a stand arm in the photo stays in the picture. The
owner has to notice both.

"Unchanged" holds for the PNG. The smaller WebP versions shown in the app are compressed like those of any
photo.
