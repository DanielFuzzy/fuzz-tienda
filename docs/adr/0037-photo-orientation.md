# 37. Photos that are upside down

Status: accepted, 2026-12-28. Adds to [ADR 0008](0008-media.md) and [ADR 0036](0036-labels-in-registration-photos.md)

## Context

A cymbal is round, so it is easily photographed with its logo upside down. The camera writes how it was held into the
file, but not how the cymbal lay. Every later step uses the picture: sorting, reading, cutting out and the shop.

## Decision

**A photo is judged before it is prepared**, by `OrientationJob` in `media`. Every photo is judged by itself, and
everything that is made of it later starts from the corrected picture.

**The provider that already reads the photos compares both ways up.** It gets the photo as it is and turned by 180
degrees, in an order that varies, and says in which one the writing on the cymbal is upright. `media` only knows the
port `OrientationJudge`, and `aiingestion` implements it. Rules such as "the bell is in the middle" prove nothing on a
round object, and local OCR would be one more program with models, for engraved and curved writing it is not made for.

**Only a certain answer turns a photo**: the confidence is HIGH and the answer names the writing. Everything else
leaves the photo as it is and asks the owner, without stopping the registration. The owner can turn every photo, and that
is never overruled.

**The original file is never touched.** `media.asset` keeps the correction, who made it, the certainty, the version of the
method and what the camera wrote. libvips turns the pictures without loss before they are compressed. Nothing is ever
mirrored, and nothing but 0 or 180 degrees is possible.

**A photo that is turned after it was cut out is cut out again**, because the stored outline no longer fits. Finished
studio pictures that joined the cymbal stay as they are.

## Consequences

- Each photo of a cymbal costs one more request with two pictures, also those added outside a scan. All go to
  the configured provider. Four are answered at a time, so a large upload takes longer until it is sorted.
- Without a provider nothing is judged or asked, and turning by hand still works.
- If the provider fails or takes longer than a minute or two, the photo goes on as "please look at it".
- What was read from a photo before it was turned by hand is not read again by itself.
- Photos from before this change are not judged. They can be turned by hand.
- How often the provider is right about real logos has not been measured. The tests use drawn pictures and a stand-in.
