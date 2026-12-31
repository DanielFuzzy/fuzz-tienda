# 62. Shareable public cymbal pages

Status: proposed, 2026-12-31.

## Context

Every cymbal shown in the public shop has its own public detail page at `/catalogo/:id`. Visitors already share those links manually, for example through the message prepared by the contact buttons. The shop should make that action obvious and easy on a phone without integrating separately with WhatsApp, Messenger, email or other individual applications.

## Decision

- Add one **Share** action to every public cymbal detail page, regardless of whether that cymbal is currently for sale. The page already decides whether a cymbal is publicly visible; sharing must not introduce a second availability rule.
- Use the browser's **Web Share API** (`navigator.share`) when it is available. Invoke it directly from the visitor's button press and provide the cymbal name, a short descriptive text, and the canonical public detail URL (`{origin}/catalogo/{id}`). The operating system/browser presents the destinations available on that device.
- If native sharing is unavailable, copy the same public URL with the Clipboard API and show a brief, accessible confirmation.
- If the Clipboard API is unavailable or fails, show the URL in a selectable/read-only field so the visitor can copy it manually.
- If the visitor closes/cancels the native share sheet, treat that as cancellation: do not show an error and do not copy automatically.
- Keep the feature in the existing Angular showroom frontend. No backend endpoint, database state, new module, provider account, SDK or environment variable is needed.
- All visible text is available in English and Spanish, following ADR 0015.

## Consequences

- Visitors can share a specific cymbal using the device's native share chooser, where supported.
- The available destinations are determined by the device, operating system and installed apps; the shop does not guarantee that every messaging app appears on every phone.
- The same stable public URL works when shared from desktop or when copied manually.
- No personal data or sharing activity is sent to the backend.
