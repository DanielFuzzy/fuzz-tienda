# 19. Selling through files for ZapLister

Status: accepted, 2026-12-25. Compared with ZapLister's own template, but no import tried yet.

## Context

Listings on Facebook Marketplace repeat what the vault already knows. ZapLister publishes them from the owner's
computer. Issue 17 asked to find out first how another program can talk to it.

What [zaplister.com](https://zaplister.com/en/) said on 2026-12-25 (features, FAQ, changelog, privacy policy,
terms, `llms.txt`; version 1.32.43):

| Way in | Finding |
|---|---|
| API, command line, MCP server, watched folder | None is mentioned anywhere |
| Local SQLite database | Exists, but is not offered to other programs. The terms forbid reverse engineering |
| Import | `.xlsx`, `.xls` or `.csv`, first sheet, one listing per row, started by hand in the app |
| Required for items | Title, price, category, condition and photos. The description is optional |
| Photos | A folder on the computer, or web addresses in `photo_urls`. One is enough |
| Other columns named | `sku`, up to 100 characters. The rest is only in the CSV template inside the app |
| Limits | Titles up to 99 characters |
| Conditions | "Used - Like new" is quoted. English and Spanish names are matched to each other |
| Reports back | None. Nothing tells another program what was published |

## Decision

**The vault makes a ZIP that the owner unpacks and imports**: a CSV file, a folder of photos per listing and a
manifest. This is not an automatic integration, and the interface says so.

**The columns come from the owner's copy of ZapLister's template.** Its names are not published, so the vault
doesn't pretend to know them. It reads the first line, suggests what goes where, and the owner checks it. A new
version of the template needs no new version of the vault. Without a template there is no export.

**Photos travel in the ZIP, not as links.** Links to the private bucket expire after minutes, and ZapLister may
publish days later. They are JPEG files without location, because ZapLister doesn't say that it reads WebP.

**The folder has a name of its own per export**, so two exports never mix. The same listings always give the same
file.

**The owner reports what happened.** `EXPORTED` never turns into `PUBLISHED` by itself. The states
`READY_FOR_REVIEW` and `PUBLISHING` of the issue are left out: a draft is always waiting for its review, and
nobody could tell the vault that publishing is under way.

**Texts are written by rules, not by AI.** They contain recorded facts only, so nothing can be invented. The
suggested condition is never "new" and never better than the recorded damage allows.

## Consequences

Three steps stay manual: unpacking, importing, and reporting back.

A local companion program would save only the unpacking, because the import has to be started by hand anyway. It
becomes worthwhile if ZapLister ever offers a way in. That would be another `MarketplaceListingProvider`.

The template of the installed version 1.32.43 has the columns `title`, `price`, `description`, `imageFolder`,
`photoUrls`, `category`, `state`, `location`, `labels`, `sku`, `groups` and `hideFromFriends`. `state` is the
condition, with "Used - Good" as its example. The vault recognises all the ones it fills.

Not verified until somebody tries it: the import itself, the right category, and "Used - Fair", which follows
Facebook's own wording. Without a verified Facebook account, the lists of categories and conditions in ZapLister
were empty.

Facebook may restrict accounts that publish a lot, as ZapLister itself warns. The vault neither signs in to Facebook
nor stores anything about the account.
