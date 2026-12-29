# 43. Older sales stand in for missing recent ones

Status: accepted, 2026-12-29. Changes the rule on age of [ADR 0042](0042-suggested-prices.md)

## Context

Version 1 of the rules left out every price older than two years. That limit was a guess. Many models sell only once in
a while, so most of them would never get a price, although it is known what buyers paid.

The rules were replayed over the owner's past sales in the order of their dates, each one judged only by the sales
before it. With two sales of the same model, the middle price was usually close to what the next buyer paid. The cases
are few, and most of the sales compared were less than two years apart, so this says little about older ones.

## Decision

**Two recent sales come first.** Then nothing older counts, as before.

**With fewer, older sales count too**, however old, if there are at least two sales together. Condition still matters.

**The certainty is then low**, however many there are, and the page says why. The day of each sale is shown.

**Old asking prices never count.** They only say what somebody hoped for.

This is version 2 of the rules. Earlier suggestions keep their version. Prices aren't corrected for inflation, because
nothing shows how much it matters here.

## Consequences

- More cymbals get a price, and more of those prices are uncertain.
- One sale is still not enough.
