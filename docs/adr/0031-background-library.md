# 31. A library of backgrounds, true sizes and small differences

Status: accepted, 2026-12-26. Replaces parts of [ADR 0018](0018-finished-studio-pictures.md)

## Context

Every studio picture used one of two backgrounds, with the cymbal at the same place and size. A splash looked as large
as a ride, and the catalog looked copied. Hi-hats photographed together lost one of the two, because the cutter kept
only what lies inside one rim. And the cases showed a real cymbal only after the owner had accepted a cut-out.

## Decision

**A background says what it suits**: the kinds of pictures (one cymbal, both hi-hats together, close-ups) and the views.
One that suits is chosen by chance, another one than last time if there is a choice. If none suits or the cymbal
doesn't fit at its size, no picture is made and the owner is told why. New backgrounds are off until they are set up.

**The size comes from the diameter.** The owner says how large a cymbal of a known diameter looks in a background.
Others follow in proportion. The rim is measured in the photo as the long axis of its ellipse, so neither the distance of
the camera nor a turned cymbal matters. Without a scale or a diameter the size is the same for all, and both the
background and the picture say so.

**Small differences have limits for each background**: place, size, framing and turning. The cymbal and its scene are
framed together, so its size in the scene stays right. The size can differ by 2 % at most, less than half an inch on
a 22 inch cymbal. Turning is off at first: it is the only one that mixes neighbouring pixels of the cymbal. The camera
angle is never changed, and close-ups have no differences.

**Every picture keeps its recipe** in `studio.composition`: background, logo, final place, size, framing, turn, light and
the number they were drawn from. The recipe holds results, not limits, so changing a background later changes nothing.
Making a picture again gives the same file, without cutting out again.

**Hi-hats together are one object.** The owner says beforehand that a photo shows both. The service looks for two rims,
keeps what lies inside either, and finds out which one is in front from the edge in the photo. Nothing is moved on its
own and nothing hidden is made up. Such a photo is not used as the face of the cymbal in the cases.

**The main photo is cut out without being asked**, at the owner's wish. The scan already picks a whole cymbal seen from
straight above as the main photo. If the rim is complete, sharp and round, and little was cut away beside it, it counts as
the front and is shown in the owner's and the public cases. Otherwise it waits for a review and the cases show the photo.
The finished picture still needs an approval.

## Consequences

- Front and back can't be told apart by measuring. If the main photo shows the back, the owner has to correct it.
- Photos that were cut out before have no measured rim. Their size comes from the width of the cut-out, which is almost
  the same for a whole cymbal.
- Pairs were tested with two copies of a real cymbal in one picture, not yet with a real photo of hi-hats.
- Light can't be measured well enough to match it. The owner says where it comes from, which only moves the shadow, and
  dark photos are named. Nothing is brightened.
- Both services have to be updated. Until the cut-out service is, pairs are tried again later.
