# 54. Recordings are played in a scene that follows the photo

Status: accepted, 2026-12-30. Changes [ADR 0051](0051-photoshoots-in-rooms-without-the-cymbal.md) and
[ADR 0052](0052-sounds-of-single-cymbals.md)

## Context

A cymbal that is struck looked like a cut-out in front of a photo of a studio. The main picture shows it straight on,
because that is best for looking at it. The stand was drawn from the front and only stood behind the cymbal: nothing held
it at its hole. The rooms were seen level, with bare bulbs and neon that the metal did not reflect, and the direction of
the light belonged to the room and not to the photo. When struck, the picture was turned like a card.

## Decision

**The sound scene is a picture of its own**, with the role `PLAYING`. It is made, approved and published like the others,
but it is not among the photos. The main picture stays the best one from the front. Until a sound scene is published,
recordings are played on the main picture as before.

**The photo decides, and nothing is turned to fit.** `PhotoSight` measures each accepted photo once: how round the rim
looks and so from how high above it was taken, where the hole is, from which side the light on the metal comes, and what
colour grey things beside the cymbal have. `ShotPlan` proposes the photo nearest to 40° above the cymbal. The owner can
choose another one. Where all photos were taken from almost straight above, the closest is used and the owner is told that
a better angle is missing. A view that was never photographed is not made up, neither by warping nor by an AI.

**The stand is computed for each picture**, at the angle of the photo and with its real hole as the origin.
`StandRenderer` follows light rays through shapes that are written down in its code, so no model, photo or licence of
anybody else is involved. What lies below the cymbal is one layer. Felt, washer, wing nut or clutch and the end of the
post are another one in front of it. The metal mirrors the room of the picture. No stand is shown when the hole was not
found, when no stand could tilt a cymbal like that, or when hi-hats are seen from high above in a room seen from the side.

**The rooms fit the camera.** `tools/rooms` draws one for each style, seen slightly from above and out of focus, with a
broad light from the upper left. The old room with the bulb is retired and stays only for pictures made in it. If the
light on the metal comes from the right, the room is mirrored, never the cymbal. A room uploaded by the owner is not,
because it could show writing. A style whose light the photo can't have come from is pointed out, and one is suggested.
The words for painted rooms ask for the same camera and light.

**It is known how each picture came about**: photo and outline by their checksums, room, version of the stand and of the
arithmetic, and everything that was measured.

**Struck, it rocks around its hole** in the plane that it really has in the photo, by at most 2.4 degrees, and comes to
rest within two seconds. The stick comes from the lower right and ends at the point. Everything is moved by the browser's
own animations, only while a sound is played. Hit points are still kept as if the cymbal was seen straight on, so the
owner's stay valid for every photo, and are converted to where they are in the picture.

## Consequences

- The best scene needs a photo from the side, at about 40°. All photos of the first cymbals were taken from 60° or higher.
- Photoshoots from before can get a sound scene with one click. Nothing changes for visitors until it is published.
- The measurements are estimates from the outline. Lenses close to the cymbal make it look a little rounder or flatter.
- Drawing a stand takes a few seconds of computing for each picture, in the background.
- Stacks, gongs and everything unusual still have no stand.
