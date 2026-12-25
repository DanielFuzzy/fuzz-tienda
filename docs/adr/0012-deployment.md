# 12. One image, one address

Status: accepted, extended by [ADR 0014](0014-railway-bucket-and-locked-start.md), 2026-12-24

## Context

The session cookie needs the frontend and `/api` on one address. The backend needs libvips beside it.
Railway hosts the application and PostgreSQL, AWS the files.

## Decision

**One image.** The backend serves the built frontend from a directory that only the image sets. A
separate web server would be a second service to run, pay for and keep in step, for one owner.
Files with a hash in their name are cached for good, pages are checked every time.

**What is public.** The files of the frontend, because the sign-in page is one of them. All data is
below `/api` and needs a session. A test fails when an endpoint appears outside the protected paths.

**Sessions** are stored in PostgreSQL and end after 7 days without use. A session holds a fingerprint
of the credentials it was made with, so changing the password ends all of them.

**Guessing the password** is limited to 10 failures per address and 100 altogether in 15 minutes. The
second limit holds even when an attacker has many addresses or can fake them. The price is that an
attacker can keep the owner from signing in. Existing sessions are not affected.

**Content security policy.** Scripts only from the application itself, files only from the bucket. Styles
may be inline, because Angular adds those of its components that way.

**Railway** is described in `.railway/railway.ts`. `railway.json`, which many guides still show, no
longer works for new services. PostgreSQL is pinned to 17, the version the tests use.

**Backups** are ordinary `pg_dump` files besides the snapshots of the host, so they can be restored
anywhere. CI makes and restores one for every change.

## Consequences

The frontend can't be deployed alone. It still could be, behind a proxy that keeps one address.

The counters of failed attempts are in memory. A second instance would count on its own, and a restart
forgets them. Everything else allows more than one instance.

At 600 cymbals with 2,400 pictures and 3,600 estimates, the median answer of every endpoint measured
on a laptop was below 30 ms, so nothing was optimized. Overviews of storage, purchases and values read
everything at once, up to 350 kB before compression. They are the first to look at if a collection grows
into the thousands.
