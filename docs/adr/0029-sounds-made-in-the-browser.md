# 29. Sounds made in the browser

Status: accepted, 2026-12-26

## Context

The owner wants quiet drums while the display case is open, and sounds for the lid and for a cymbal that is picked up
or put back. Nobody else may have rights to any of it.

## Decision

**No recordings.** `drum-kit.ts` makes every sound from waves and noise with the Web Audio API. The beat, eight bars at
88 beats a minute, was written for this shop. There is no file to download, no license, and no service to ask. The beat
is rendered once per visit, when the case is first open, and then repeats without a seam.

**It follows the case.** The beat starts after the lid is up and stops when the case is closed, the shop is left, or the
tab is hidden. It is much quieter than the other sounds. The lid makes its sounds only when a visitor moves it, not when
a link opens the case. The cymbal at the front of a column counts as picked up. A large one sounds lower and rings longer.

**One switch in the header** turns everything off. The choice is kept in the `localStorage` of the browser. Sound is on
at first, because it only begins with a click on "Open the case".

## Consequences

- Browsers allow sound only after a click or a key. After loading an open case again, the beat starts with the first
  click.
- The sounds are synthetic. Recordings of the owner's own cymbals could replace them later, in the same places.
- Without Web Audio the shop works the same, silently.
