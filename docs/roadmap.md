# Roadmap

| Phase | State |
|---|---|
| 0 Repository and architecture | Done |
| 1 Backend and frontend foundations | Done |
| 2 Core collection | Done |
| 3 QR management | Done |
| 4 Storage management | Done |
| 5 Media and S3 | Done, not yet tried on AWS |
| 6 Acquisitions and currencies | **Next** |
| 7 AI ingestion | Planned |
| 8 Valuation | Planned |
| 9 Quality and deployment | Planned |

## Next increments

1. **Acquisitions.** Manual entry first, with the original currency kept; then evidence files, which
   reuse the media uploads.
2. **AI ingestion.** The provider port and the review screen; needs a provider.

Left out of media so far: duration, codec, sample rate and channels of recordings, resumable uploads,
and a library page across all cymbals.

The dashboard gains cost and value figures as those phases deliver real data.

## Before the first production deployment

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
| AI provider | None chosen; it will sit behind a port |
| Reporting currency | None chosen; it will be a setting |
| Storage case dimensions | Entered as data, never hardcoded |
| Retention of original images | Kept until a policy is approved, also after removal in the app |
| Valuation data source | Manual estimates first |

## Later ideas

Collection audit by scanning, kit configurations, condition comparison, sound library, analytics.
