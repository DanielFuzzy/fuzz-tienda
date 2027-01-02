# 72. Searches for cymbals set aside what is no cymbal

Status: accepted, 2027-01-02. Builds on [ADR 0056](0056-ebay-for-gear-scout.md) and
[ADR 0057](0057-what-is-a-good-deal.md). Issue [#106](https://github.com/DanielFuzzy/fuzz-tienda/issues/106)

## Context

A search for cymbals asks eBay for the word "cymbal", so it also brings in stands, arms, bags, felts and shirts. Results
were checked for price, condition, country and buying format, never for what the item is.

- eBay documents no way to leave words out of a search of the Browse API.
- A search can name one category. Sellers sometimes choose the wrong one, and eBay keeps older cymbals in another one.
- Words alone don't decide: "20 ride with bag" is a cymbal, "cymbal bag 20 inch" is not, and "hi-hat stand" even names a
  type of cymbal.
- No eBay content goes to an AI (ADR 0056).

## Decision

**Fixed rules look at every find of a search for cymbals** (`CymbalScreen`), in this order:

1. The title names an accessory of our list: set aside. Unless it only comes along with a cymbal named before it, as in
   "ride with bag", "18 crash & stand" or "crash, case included".
2. eBay lists it in another category, and the title has no type of cymbal with a size or the word "cymbal": set aside.
3. Anything else stays. In doubt a find stays, because one too many costs a glance and a missed one is lost.

Words that the search itself asks for don't count against a find, so a search for cymbal bags still works. A find that a
search for other equipment also brought in is left alone.

**Nothing is deleted.** Finds set aside have their own place, *Filtered out* (first called *Not a cymbal?*), with the reason. *This is a cymbal* brings
one back, and the rules never touch it again. Saved, judged, contacted and bought finds are never set aside. The numbers
of new finds leave out what is set aside.

**Only cymbals** is a button beside the lists (added 2027-01-02). It shows what is surely a cymbal, on any list and from a
search for any equipment: listed among cymbals, or with a type and a size or a maker in the title, or confirmed by the
owner. It is stricter than the rules above, so what is in doubt shows only while it is off. The browser remembers it.

**Words of the owner** (added 2027-01-02) belong to one search, for any equipment: up to 30 whole words or phrases that a
title must not have. They are checked here, because eBay documents no way to leave words out. A find of several searches
stays while one of them has nothing against it. Changing the words looks again at what the search found. A word that the
search itself asks for is refused. Bringing such a find back doesn't say that it is a cymbal.

**Known finds are looked at too.** Each result remembers the version of the rules (`CymbalScreen.RULES`). Raising it
makes the application look at all kept finds again, a few hundred at a time.

**The category is read from eBay's answer**, and not asked for in the search, so a cymbal in the wrong category is still
found. The numbers 41441 (Cymbals) and 181171 (Vintage Cymbals) are known for eBay United States only. Elsewhere another
category says nothing. The owner can still enter a number in a search to get fewer results from eBay.

## Consequences

- The list of words is a judgement. A cymbal whose title breaks the pattern, such as "hi-hats & stand" without a size,
  is set aside and has to be brought back.
- The number of new finds of a run still counts everything it stored.
- Finds from before have no category yet, so until they are seen again only their title decides.
- Words of the owner's own for each search, and learning them from *Not what I searched for*, are the next step.
