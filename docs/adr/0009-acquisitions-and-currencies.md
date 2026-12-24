# 9. Acquisitions, exchange rates and listing pages

Status: accepted, 2026-12-24

## Context

Cymbals are bought in different currencies, from shops, marketplaces and people. The owner wants
totals in one currency without losing what was really paid. Listings disappear, and many sites
refuse automated access.

## Decision

**Records.** An acquisition belongs to one cymbal. A cymbal can have several, because it can leave and
come back. Price, shipping, and fees and taxes share one currency. An unknown amount stays empty and
is never read as zero; without a price there is no total. A lot of several cymbals is split by hand.

**Conversions** are kept beside the record and never change it. Each one stores the original total,
target currency, rate, rate date, source and result, one per target currency. It counts only while it
matches the total and date of the record. Changing the reporting currency adds conversions in the
background, through the outbox. No reporting currency is assumed until the owner chooses one.

**Rates** are those of the day of purchase, behind the `RateProvider` port. The adapter uses
Frankfurter (MIT, no key): first the European Central Bank's rates, from 1999, then Frankfurter's
average of several central banks, which covers more currencies. It receives two currency codes and a
day, nothing about the purchase. If no rate exists or the date is unknown, the owner enters one. That
rate is never replaced by a lookup while the total and date stay the same.

**Totals.** The collection cost covers the cymbals in the collection now. Spending by year covers
everything ever paid, including for cymbals that have left. Both say what they leave out.

**Condition.** The advertised condition is part of the acquisition. The observed one stays in the
condition assessments, so a seller's claim never becomes the condition of the cymbal.

**Evidence** is media of its own kind: pictures or PDF, stored under the acquisition and kept out of
the gallery. Removing an acquisition hides it and keeps its files in the bucket.

**Listing pages.** The backend can read the product data a page publishes about itself (JSON-LD and
meta tags). It names itself honestly, does not log in, and does not work around a refusal. The result
only fills empty fields of the form; nothing is saved. As the owner supplies the address, private and
local addresses are refused when the name is resolved, which also covers redirects and names that
point inside.

## Consequences

On the day this was written, eBay, Reverb, Sweetwater and two other shops refused the reader, and
Facebook showed it no data. Typing and screenshots are the main way in, and reading is a shortcut for
the shops that allow it. Reading screenshots belongs to the AI phase.

If Frankfurter is unreachable, a conversion is tried five times and then reported, with a button to
try again. Original amounts are always available.
