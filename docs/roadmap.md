# Roadmap

| Phase | State |
|---|---|
| 0 Repository and architecture | Done |
| 1 Backend and frontend foundations | Done |
| 2 Core collection | Done |
| 3 QR management | Done |
| 4 Storage management | Done |
| 5 Media and S3 | Done, not yet tried on AWS |
| 6 Acquisitions and currencies | Done |
| 7 AI ingestion | Done, not yet tried with a real key |
| 8 Valuation | Done, with estimates by hand |
| 9 Quality and deployment | **Next** |

## Next increments

1. **Quality and deployment.** A security and performance review, then what is listed below.

Left out of media so far: duration, codec, sample rate and channels of recordings, resumable uploads,
and a library page across all cymbals.

Left out of acquisitions so far: splitting one purchase over several cymbals, and mixed currencies in one
purchase.

Left out of valuation so far: what a sale brought in, the value of the whole collection over time, and
automatic market prices (issue 15).

Left out of AI ingestion so far: suggestions for cymbals that are already registered, and keeping what
was typed into the form of an unfinished draft.

## Before the first production deployment

Accounts, keys and addresses are placeholders. The GitHub issues 6 to 10 track replacing them,
and 11 and 12 the hosting and the exchange rate service.

- Choose the public https address (`CYMBAL_PUBLIC_URL`) before printing labels. They contain it for
  good, so a later change of domain needs a redirect from the old one.
- Try scanning on real phones; so far it is tested with a simulated camera.
- Limit repeated sign-in attempts.
- Serve the frontend and `/api` from one origin, which the session cookie depends on.
- Decide on session persistence: a restart currently signs the owner out.
- Create the bucket and its access policy, see [Media storage](media-storage.md), and try it.
- Dockerfiles (the backend's needs libvips), Railway configuration, database backups and a restore test.

## Open decisions

| Decision | Working assumption |
|---|---|
| Account model | One owner, see [ADR 0003](adr/0003-single-owner-access.md) |
| One or several collectors | One. Several would add an owner id to every aggregate |
| AI provider | Claude, behind a port, see [ADR 0010](adr/0010-ai-ingestion.md). No account yet |
| Reporting currency | A setting on the Acquisitions page, empty until chosen |
| Storage case dimensions | Entered as data, never hardcoded |
| Retention of original images | Kept until a policy is approved, also after removal in the app |
| Valuation data source | None yet. Estimates by hand, see [ADR 0011](adr/0011-valuation.md) |

## Later ideas

Collection audit by scanning, kit configurations, condition comparison, sound library, analytics.
