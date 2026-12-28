# 35. From a scanned label to the place of its cymbal

Status: accepted, 2026-12-28. Adds to [ADR 0006](0006-qr-labels.md)

## Context

The owner has 100 stickers from another printer. They contain plain text such as `FT-0123456789ABCDEF`. They were read
on a Samsung phone, but there were problems on an iPhone. A scan should lead to the cymbal and to its place.

## Decision

**The payloads stay as they are.** What was wrong was how the camera pictures were read, not what the codes contain.

**The page of a cymbal begins with its place:** flight case, column and position, or that it is out, or that it has
none. Each flight case is one drawer of the model. The place always comes from `storage`.

**A free or unknown label can be linked right after the scan.** The owner chooses the cymbal and confirms.

**jsQR stays, but sees more.** The scanner reduced every picture to 800 pixels. It now takes turns between the centre
in the camera's own detail and the whole picture. It asks for a larger picture, goes on after the phone has paused or
ended the camera, and says so when it finds a code without readable text.

**The scanner shows numbers about the camera** for finding out why a phone doesn't read a label. They stay on the
screen and never include what a code says.

Another decoder, such as ZXing compiled to WebAssembly, would have to be downloaded to the phone and allowed by the
content security policy. It is worth that only if a real iPhone still fails with sharp pictures.

## Consequences

- No printed label has to be replaced.
- The camera of a phone shows the plain text of these stickers and can't open the app with them. Labels made by the
  vault contain an address, and they do open it.
- What happens on an iPhone can only be confirmed with one. The tests use drawn pictures and a simulated camera.
