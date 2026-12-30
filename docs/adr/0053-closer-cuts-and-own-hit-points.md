# 53. Closer cuts, and hit points that the owner drags

Status: accepted, 2026-12-30. Changes [ADR 0052](0052-sounds-of-single-cymbals.md)

## Context

The first real recordings were quiet, in a room that can be heard. They kept seconds of room and the click of the mouse,
because the app only looked 35 dB below the loudest moment and cut the end only after 1.5 seconds of evenness. All three
sounds of a hi-hat had the same hit point, so only the last one could be seen.

## Decision

**The room is measured first.** Its level is that of the quietest moment that lasts. What rises 6 dB out of it is a
sound. The one that is loud and long is the strike, so a short click before or after it doesn't count. Several strikes
of about the same loudness stay together.

**The ringing ends where it sinks into the room.** That is sure when the recording ends as quietly as it was before the
strike, or stays even for 1.5 seconds. Then 0.3 seconds stay and fade away. Otherwise nothing is cut at the end and the
owner is told, as before. The rules on volume and on not changing the sound stay as they are.

**What was cut by the app before is prepared again** when this version starts, as one more version of each recording.
Visitors keep hearing the approved one until the owner approves the new one. Cuts made by hand stay.

**Every cymbal can have its own hit points.** The owner drags them on the cut-out picture of the cymbal, or moves them
with the arrow keys. They are saved together, exactly as shown. Without them the usual points of the type count, and
those make room for each other, so that none hides another. The usual points can be dragged in the same way.

## Consequences

- In a noisy room the last, very quiet ringing can't be told from the noise and is cut. The original stays, and the
  owner can set the end by hand.
- Cutting closer doesn't make a quiet recording louder. The limit of 6 dB stays, so a higher level of the microphone is
  the better help.
- Two hit points that the owner puts on the same place do cover each other.
