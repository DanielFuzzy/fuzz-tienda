# Working on CYMBAL VAULT / Fuzz Tienda

A shop and private inventory for used cymbals, each one of a kind. Visitors see "Fuzz Tienda", the code says "CYMBAL
VAULT". **This repository is public, and every push to `main` deploys to the live shop.**

## Read first

- [README.md](README.md): what works, how to run and check it
- [docs/architecture.md](docs/architecture.md): modules and their borders
- [docs/adr](docs/adr): why things are as they are. Read the record of an area before changing it
- [docs/deployment.md](docs/deployment.md): settings and outside services
- [docs/estafeta-members.md](docs/estafeta-members.md): fees, import tax and open questions behind the delivered cost

## Fees, taxes and rates

Before building or changing any fee, tax, rate or limit:

1. Read the official source, including its help pages and calculator, not only the issue or our own records.
2. Work through at least one real example, with cases at and around every limit, and make them tests.
3. Cover what is unknown, such as a missing origin. Use what the listing already says before assuming the worst.
4. Write down the source, the date and what it leaves open. Where sources disagree, say so and which one we follow.
5. Mark what is assumed or estimated on the page too.

This comes from a real mistake: a cymbal of $49.95 with "Made in USA" in its title was quoted with 33.5% import tax
instead of none (#143).

## The owner decides

- The app suggests. Nothing is approved, priced, published, bought, sent or moved without the owner.
- Never invent prices, listings, sources, measurements, models or damage. Unknown is never zero.
- Asking prices are not sales. Mexico (MXN) and the United States (USD) are separate markets, and one is never
  converted into the other as a market price.
- Never redraw, repair or recolour a cymbal. Keep every original photo and recording.
- Printed QR labels must keep working, so their contents never change.
- Publishing through ZapLister and Facebook (#17) is on hold. Ask before working on it.

## Private stays private

- Never commit secrets, real QR contents, purchases, sales, customer data, postal addresses, client numbers, photos or
  recordings. The same goes for issues and pull requests.
- The shop never shows storage places, costs, sellers, notes, serial numbers or private evidence. The server leaves them
  out, not the page.
- When the handling of personal data changes, change the privacy notice and its date as well (ADR 0064).

## Changing code

- Work on a branch and open a pull request to `main`. Merge only when the owner says so and all four checks are green.
- Modules use each other only through their `api` package. `ArchitectureTest` enforces it.
- Texts of the pages are written in English and translated in `frontend/src/app/shared/i18n/es.ts`.
- Record a decision that others need to know as a new ADR.
- Say what was not tested. Never skip a failing test silently.

```
cd backend  && ./mvnw spotless:apply && ./mvnw test     # fast, no Docker; `verify` adds the integration tests
cd frontend && npm run format && npm run lint && npm test -- --watch=false && npm run build
```

The browser tests in `e2e` leave test cymbals behind. Never run them against a copy with real data.
