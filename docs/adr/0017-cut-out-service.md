# 17. Cutting out in a service of its own, with a review of every photo

Status: accepted, 2026-12-24. Continues [ADR 0016](0016-studio-pictures.md)

## Context

The owner wants cymbals cut out by a service on Railway instead of a paid one, so that photos stay in the
project. The model needs about 3 GB, and Railway charges for memory in use.

## Decision

**A small Python service** in the folder `cutout`, because the model and OpenCV are at home there. It has one
address, no database and no public domain, and wants a shared secret all the same. It is not a second home for
business rules: it measures, the `studio` module decides.

**No reports to anybody.** ONNX Runtime tells Microsoft about its use unless it is told not to. The service
turns that off.

**One process per photo.** The server itself uses a few megabytes. Only a process that ends surely gives its
memory back.

**BiRefNet with the small backbone**, MIT licence. The file is pinned by its checksum and part of the image, so
nothing is downloaded while it runs.

**Measurements instead of confidence.** The rim is fitted as an ellipse. What lies outside it, such as the stand,
is removed; nicks inside it stay. The service reports how much of the rim is visible, how round it is, whether
it found the hole and how wide the edge is.

**The owner reviews every photo for now.** Issue 25 wants clear photos to go on alone. That needs limits that
were tried on more than one cymbal, and something that tells front from back. Until then a wrong cut would
pass unseen.

**No batch object.** The photos of a cymbal are the batch, and each has its own state and its own work entry.

## Consequences

A photo took from 17 seconds to almost two minutes on a laptop that was short of memory. On
Railway the first one took less than a minute with 8 threads, and up to 3.6 GB were measured.

Not recognised yet: counters and text on the cymbal, and a stand arm that touches the rim in a close-up. The
page asks for photos without the first, and the review has to catch the second. There is no way to correct a
mask by hand; the owner can discard it or use another photo.

The model file comes from the release page of the rembg project. If it disappeared, new images could not be
built until another source is entered.
