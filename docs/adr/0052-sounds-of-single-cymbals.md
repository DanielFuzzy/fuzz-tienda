# 52. Every cymbal has its own sound

Status: accepted, 2026-12-30. How recordings are cut and where a cymbal is struck changed with
[ADR 0053](0053-closer-cuts-and-own-hit-points.md), and the picture in which it is struck with
[ADR 0054](0054-a-scene-for-playing.md)

## Context

Buyers want to hear a cymbal before they buy it, and two of the same model don't sound the same. The owner records with
a microphone at home, in several formats, and with silence and different volumes.

## Decision

**A new context, `sounds`**, owns what can be recorded (categories), which of them each type of cymbal needs, the
recordings and their prepared versions (takes). The files stay in `media`, where recordings already were. Whether a
cymbal is ready is always calculated, never stored, so a change of the categories counts at once and deletes nothing.

**The original is never changed.** A take is a new MP3 file, made in the background:

- Silence is cut only where it is clear: 0.05 seconds stay before the first sound and one second after the ringing. When
  the end is not certain, nothing is cut there and the owner is told. The owner can cut by hand.
- The volume changes by one factor for the whole recording, so that the true peak is at most -1 dBTP and nothing is
  raised by more than 6 dB. There is no equalizer, compressor, limiter or noise removal.
- Clipping, noise, a cut-off ending and damaged parts are measured and shown as hints. They are not proof.

**FFmpeg runs as a separate program**, as libvips does ([ADR 0008](0008-media.md)), so a file that crashes it can't take the application
down. It only translates between formats. What is cut and how loud it gets is decided in plain Java that can be tested.
Its type comes from the first bytes of a file, not from its name, and FFmpeg may only read that one file.

**Nothing is claimed that nobody knows.** Microphone and interface stay empty until the owner enters them. The name that
the browser gives a device is kept as just that. Compressed files have no bit depth.

**Visitors hear approved takes only**, through the application, never from the bucket. Rejecting one takes it off at
once. A browser that already loaded it may keep it for ten minutes.

**On the page of a cymbal** the same card switches between photos and sound. Its buttons are the approved recordings
that belong to the type, so a crash has one and a ride may have three. The stick strikes when the sound is really heard,
not when it is asked for. Those who asked their device for less motion see a mark instead. The points are marked only on
a photoshoot picture, because only there is it known where the cymbal is.

## Consequences

- The image grows by FFmpeg. A part of it for graphics cards, 200 MB, is removed, and the build checks that both
  programs still start.
- Where to strike is a usual point for each type, not measured on the cymbal.
- Browsers record Opus or AAC, which both lose a little. For the best sound, upload WAV files.
