# 6. QR labels: fixed payloads, private profiles, decoding in the browser

Status: accepted, 2026-12-24

## Context

Labels are physical. Some are printed by the vault, others are bought with codes that the vault does
not control. A label outlives software releases and may be seen by strangers.

## Decision

- Store the full text of every code and look labels up by its SHA-256, without normalising it.
- Put `CYMBAL_PUBLIC_URL` plus a random code in generated labels. The address has no default outside
  development, and codes that imitate it are refused as preprinted labels.
- Require sign-in to see what a label identifies, also for generated ones.
- Draw images on the server with ZXing at error correction level Q, always from the stored payload.
- Decode camera frames in the browser with jsQR, loaded on first use. The browser's own
  `BarcodeDetector` is missing in Safari. No picture leaves the device.

## Consequences

Reprints are identical. Strangers who scan a label only reach the sign-in page. Moving to another
domain requires keeping the old address as a redirect, or new labels. Native cameras cannot open
preprinted codes in the vault. jsQR is stable but rarely updated; only `qr-scanner.ts` uses it, so it
can be replaced there. Assignment history is not kept beyond the published events.
