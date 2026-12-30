# 51. Photoshoots put the real cymbal into a room that never saw it

Status: accepted, 2026-12-30. Builds on [ADR 0017](0017-cut-out-service.md) and
[ADR 0031](0031-background-library.md). Rooms, stands and light changed with [ADR 0054](0054-a-scene-for-playing.md)

## Context

The owner wants the look of a professional photo studio without having one, but a buyer must see exactly the cymbal they
get. A model that paints or edits a whole picture redraws logos, hammering and scratches, also when it is told not to.

## Decision

**The painter never sees the cymbal.** It gets a description of an empty room and returns a background, nothing else.
A photoshoot takes photos that were already cut out and accepted in the studio, so there is no second way to group,
upload or cut out. Three layers are put together by plain arithmetic:

1. the room: built in, uploaded, or painted by `gpt-image-2.6-sunburst`, another one with `CYMBAL_AI_IMAGE_MODEL`;
2. a stand and a soft shadow, always behind the cymbal. The stands are drawn by `tools/stands` in this repository, so
   nobody else has rights in them;
3. the cymbal. Where its mask is solid, the pixels of the photo are copied, or evenly shrunk. No filter touches them.
   A test compares them one by one.

**Only what was photographed.** Each photoshoot has a main picture, another angle, the back, the side and a close-up. A
purpose without a suitable photo is "not available" and is never made up. The back and two hi-hats on each other get no
stand.

**The owner decides twice.** Single pictures are approved, rejected or made again, which adds a version and never
replaces one. Publishing is a step of its own. An earlier photoshoot stays public until then, and can be brought back.

**Painting costs money**, so it happens only after a click on that choice. It is never chosen beforehand, also not when
something is tried again. A room that was painted is kept and can be used again. Without a key for OpenAI the page says
so and offers the other rooms.

## Consequences

- The light of a room can differ from that on the cymbal. Correcting it would change the cymbal, so another room is the
  way out.
- Larger cymbals look larger, but by less than in reality. The picture is not a measurement.
- Small photos are refused, because enlarging would invent detail.
- Only one built-in room comes with the app, for the dark premium style. The two other styles need a painted or
  uploaded one.
