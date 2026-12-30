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
| 9 Quality and deployment | Done, not yet deployed |

## Next increments

1. **First deployment**, with the list below.
2. **Studio pictures**, see [issue 25](https://github.com/DanielFuzzy/fuzz-tienda/issues/25). Built with
   the owner's own background and logo. Still missing: recognising the view and counters by AI, and a test on
   more cymbals.
3. **Selling with ZapLister**, see [issue 17](https://github.com/DanielFuzzy/fuzz-tienda/issues/17). Built up
   to the file that ZapLister imports. Still missing: a test with ZapLister's real template and program.
4. **Purchases by email**, see [ADR 0020](adr/0020-purchases-by-email.md). Built. Still missing: a real account
   ([issue 35](https://github.com/DanielFuzzy/fuzz-tienda/issues/35)).
5. **Purchases from eBay** through its official interface, see [issue 34](https://github.com/DanielFuzzy/fuzz-tienda/issues/34). Not started.
6. **The two drawers**, see [ADR 0021](adr/0021-drawers.md). Built. Still missing: a comparison with photos of
   the real cases, and verified limits.
7. **For sale before it arrives**, see [ADR 0022](adr/0022-for-sale-before-it-arrives.md). Built. Still missing:
   reminders for late parcels, and states fetched from carriers.
8. **Looking into a column, and the public collection**, see
   [ADR 0023](adr/0023-looking-into-a-column-and-the-public-collection.md). Built.
9. **One button and a queue to approve**, see [ADR 0025](adr/0025-one-button-and-a-queue.md), with places for several
   cymbals together, see [ADR 0024](adr/0024-several-cymbals-at-once.md). Built. Still missing: a test of the sorting
   and reading with real photos and a real AI key.
10. **A shop window for the two cases**, see [ADR 0026](adr/0026-a-shop-window-for-the-two-cases.md). Built. Still
    missing: the real WhatsApp number and Facebook page
    ([issue 66](https://github.com/DanielFuzzy/fuzz-tienda/issues/66)), and logos of the brands.
11. **Gifts to find in the cases**, see [ADR 0027](adr/0027-gifts-to-find-in-the-cases.md) and
    [issue 65](https://github.com/DanielFuzzy/fuzz-tienda/issues/65). Built. Still missing: a test on a real phone.

Left out of media so far: resumable uploads.

Left out of photoshoots and sounds so far: comparing the sounds of two cymbals (issue 53), more than one built-in room,
and strike points found on the picture by themselves. The owner drags them ([ADR 0053](adr/0053-closer-cuts-and-own-hit-points.md)).

Left out of acquisitions so far: splitting one purchase over several cymbals, and mixed currencies in one
purchase.

Left out of valuation so far: what a sale brought in, the value of the whole collection over time, and
automatic market prices (issue 15).

Left out of sales so far: texts written by AI, a price that changed after publishing, and the amount a sale
brought in.

Left out of AI ingestion so far: suggestions for cymbals that are already registered, and pictures that an email
only links to.

## Before the first production deployment

[Deployment and operation](deployment.md) has the steps. What is left needs accounts, money or a phone:

- Choose the public https address before printing labels. They contain it for good, so a later change of
  domain needs a redirect from the old one (issue 10).
- Create the bucket and try photos, recordings and receipts on it (issue 7).
- Create the Railway project, the database and its backups (issues 8 and 11).
- Set the real owner account (issue 9) and, if wanted, the AI key (issue 6).
- Try scanning on real phones; so far it is tested with a simulated camera.
- Turn on Dependabot alerts and security updates in the repository settings.

## Open decisions

| Decision | Working assumption |
|---|---|
| Account model | One owner, see [ADR 0003](adr/0003-single-owner-access.md) |
| One or several collectors | One. Several would add an owner id to every aggregate |
| AI provider | OpenAI, or Claude by a setting, see [ADR 0013](adr/0013-scan-a-cymbal.md). No key yet |
| Reporting currency | A setting on the Acquisitions page, empty until chosen |
| Storage case dimensions | Unknown. Limits of a column are entered as data, the drawing is not to scale |
| Weight limit of a drawer | 300 kg, marked as not verified until the owner confirms it |
| Retention of original images | Kept until a policy is approved, also after removal in the app |
| Valuation data source | None yet. Estimates by hand, see [ADR 0011](adr/0011-valuation.md) |

## Later ideas

Collection audit by scanning, kit configurations, condition comparison, analytics.
