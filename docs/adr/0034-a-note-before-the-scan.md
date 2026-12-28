# 34. A note before the scan, typed or spoken

Status: accepted, 2026-12-27. Continues [ADR 0025](0025-one-button-and-a-queue.md).

## Context

The owner often knows something that no photo shows, such as where the cymbals come from, or what one of them
weighs. Until now that could only be said afterwards, cymbal by cymbal. It should be possible once, before the scan
begins, and without typing.

## Decision

**One optional note for the whole scan.** It belongs to the `PhotoBatch`, can be changed until the scan begins, and
goes with every request about it: sorting the photos, reading each cymbal, and reading one again. A draft doesn't copy
it. `BatchDrafts.noteAbout` finds it, so photos that are moved later get it too.

**It is true, but not about every cymbal.** The AI is told to use what counts for all of them or clearly for the
one it is reading, and to say so with low confidence when it can't tell. A value that comes from the note quotes it. A
later note about one cymbal counts more. Nothing is recorded before the owner approves it, as before.

**The scan still starts by itself.** The note can be written next to the button, before the photos are chosen. On the
page that sends the photos it can be written too: touching it stops the automatic start, and the owner presses "Start
the scan". Who has nothing to say gets no further click.

**Speech becomes text before it is used.** The browser records, `POST /api/speech` passes the recording to OpenAI, and
the text is added to the field, where the owner can correct it. `SpeechTranscriber` is a port of its own, because not
every provider of `CymbalAnalyst` can do this. With Claude, or without a key, there is no microphone button.

**`gpt-transcribe`.** OpenAI recommends it for recordings, and shuts its earlier models down on 2027-02-26. It is told
to expect Spanish and English, and gets the names of common brands as hints. It uses the key that is there already.

**Recordings are not kept.** They are never stored or logged by the vault, only signed-in requests are accepted, and
they are limited to 10 MB. The page stops after three minutes and turns the microphone off. The header
`Permissions-Policy` allows the microphone for the vault itself and for nobody else.

## Consequences

- Each recording is one more paid request to OpenAI, and is heard by OpenAI under the terms of the account.
- Browsers only give a microphone to pages with https, or on localhost.
- The owner can still miss the moment when a single photo is sent quickly. Then a note about the cymbal does the same.
