# 43. A weight is estimated from cymbals that were weighed

Status: accepted, 2026-12-29. Changes [ADR 0021](0021-drawers.md), which said that a weight is never derived from a
diameter. First step of [issue 85](https://github.com/DanielFuzzy/fuzz-tienda/issues/85)

## Context

Most cymbals have no weight. The owner wants a likely value with a range and its reasons, to approve or change, and
never in place of a measurement.

## Decision

**Only the owner's own scale is evidence.** An estimate is never based on another estimate. No typical weights are
built in, because no source for them was found that can be checked.

**Fixed rules calculate, not an AI.** The best kind of evidence wins, and kinds are never mixed.

| Evidence | Needed | Range at least | Certainty |
|---|---|---|---|
| Same model, which includes the size | 1 | ± 10 % | Fair, good from three |
| Same maker, line and type, at most 2 inches apart, adjusted to the area | 1 | ± 20 % | Low |
| Same type of any maker, at most 1 inch apart, adjusted to the area | 3 | ± 30 % | Low |

The likely value is the middle one, and the range covers every weight it is based on. If the heaviest is more than 1.5
times the lightest, the certainty is low and the page says so. These numbers are judgements, not findings.

**With too little evidence the weight stays unknown.** Bells, gongs and effects are never compared across lines.
Hi-hats only follow their own model, because nothing says whether one or both were weighed.

**An estimate is worked out when somebody looks, and not stored.** It can't be out of date. What the owner accepts,
changed or not, becomes the weight with the source "estimated". The server refuses that for a cymbal that was weighed.

**A weighed cymbal shows what the others would have suggested**, and the difference. That is how the rules are
checked.

**Customers never see a weight that was not measured**, neither in the shop nor in the text of a listing. The text
used to state it as a fact.

## Consequences

- An accepted estimate works like every other one: counted apart in the drawers, never compared with a limit, and used
  for the balance when a place is suggested.
- Weighing a few cymbals of the common models helps the most. With few weighed ones there is often no estimate.
- Earlier estimates can't be looked up, only recalculated.
- Texts of listings that were written before keep their weight until they are written again.
- Weights stated by makers or shops are a later step, together with the search for prices. They need a source and a
  date.
