# Roadmap

| Phase | State |
|---|---|
| 0 Repository and architecture | Done |
| 1 Backend and frontend foundations | Done |
| 2 Core collection | Done |
| 3 QR management | **Next** |
| 4 Storage management | Planned |
| 5 Media and S3 | Planned |
| 6 Acquisitions and currencies | Planned |
| 7 AI ingestion | Planned |
| 8 Valuation | Planned |
| 9 Quality and deployment | Planned |

## Next increments

1. **QR labels.** One `QrLabel` model for generated and preprinted codes, with a unique lookup key
   and the lifecycle AVAILABLE, ASSIGNED, LOST, RETIRED. `/q/{code}` resolves generated codes.
   Preprinted codes resolve only inside the app, and scanned content is never used as a redirect.
   Camera access needs HTTPS on a phone, so test it on a deployed or tunnelled address.
2. **Storage.** Units, stacks and bottom-to-top order; then recommendations; then confirmed moves
   with history.
3. **Media.** Upload sessions with presigned URLs, then the transactional outbox and the WebP worker.
   Confirm the encoder and HEIC decoder choice first.

The dashboard gains cost, value and storage figures as those phases deliver real data.

## Before the first production deployment

- Limit repeated sign-in attempts.
- Serve the frontend and `/api` from one origin, which the session cookie depends on.
- Decide on session persistence: a restart currently signs the owner out.
- Dockerfiles, Railway configuration, database backups and a restore test.

## Open decisions

| Decision | Working assumption |
|---|---|
| Account model | One owner, see [ADR 0003](adr/0003-single-owner-access.md) |
| One or several collectors | One. Several would add an owner id to every aggregate |
| AI provider | None chosen; it will sit behind a port |
| Reporting currency | None chosen; it will be a setting |
| Storage case dimensions | Entered as data, never hardcoded |
| Retention of original images | Kept until a policy is approved |
| Valuation data source | Manual estimates first |

## Later ideas

Collection audit by scanning, kit configurations, condition comparison, sound library, analytics.
