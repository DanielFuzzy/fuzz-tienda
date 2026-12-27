# 29. Drums in the shop

Status: accepted, 2026-12-26. Recordings instead of generated sounds since 2026-12-27

## Context

The owner wants a quiet, smooth loop of drums while the display case is open, and sounds for the lid and for a cymbal
that is picked up or put back. The shop is commercial, so every sound needs rights for that. The first version made all
sounds from waves and noise. Its cymbals sounded like a synthesizer, which the owner did not want.

## Decision

**A real drum kit.** All sounds are mixed from single hits of "Big Rusty Drums" by Karoryfer Samples, an acoustic kit in
the public domain (CC0 1.0). Nothing is generated. The beat, eight bars at 75 beats a minute, was written for this shop.
[docs/sounds](../sounds/README.md) says which hits, and has the script that mixes them.

**It follows the case.** The beat starts after the lid is up and stops when the case is closed, the shop is left, or the
tab is hidden. It is much quieter than the other sounds. The lid makes its sounds only when a visitor moves it, not when
a link opens the case. The cymbal at the front of a column counts as picked up. A large one sounds lower.

**One switch in the header** turns everything off. The choice is kept in the `localStorage` of the browser. Sound is on
at first, because it only begins with a click on "Open the case".

## Consequences

- About 0.4 MB are loaded with the sound on: the beat once the case is open, the few small ones with the first click.
- Browsers allow sound only after a click or a key. After loading an open case again, the beat starts with the first
  click.
- A drum track from YouTube was considered. Its terms allow only non-commercial use and no copies, so it would need a
  license first.
- Recordings of the owner's own cymbals could replace the crash later.
- Without Web Audio, or without the files, the shop works the same, silently.
