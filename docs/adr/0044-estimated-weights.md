# 44. The weight of a new cymbal is searched, or else estimated

Status: accepted, 2026-12-29. Changes [ADR 0021](0021-drawers.md), which said that a weight is never derived from a
diameter. For [issue 85](https://github.com/DanielFuzzy/fuzz-tienda/issues/85)

## Context

The owner doesn't want to type weights. A new cymbal should already have the best weight that can be found, with how
accurate it is, so that only the approval is left. It must never pass for a measurement.

## Decision

**The best kind of evidence wins, and kinds are never mixed.** Fixed rules choose and calculate, not the AI.

| Evidence | Range at least | Certainty |
|---|---|---|
| 1. Cymbals of the same model that the owner weighed | ± 10 % | Fair, good from three |
| 2. Weights stated on the web for this model and size | ± 10 % | Fair, good from two pages |
| 3. Weighed cymbals of the same line, type and thickness, at most 2 inches apart, adjusted to the area | ± 20 % | Low |
| 4. Calculated: area × mean thickness × density of the alloy | ± 20 % if the thickness is known, else ± 30 % | Low |

The likely value is the middle one, and the range covers every weight it is based on. If the heaviest is more than 1.5
times the lightest, the certainty is low, and the next kind of evidence is tried first.

**The AI only searches.** `CymbalAnalyst.searchWeight` lets OpenAI or Claude search the web, and returns weights with
their pages, the thickness and the alloy. The server drops every weight whose page was not among the results of the
search, because a model can make up an address. It also drops weights that are 1.7 times above or below the
calculation: those are other units, parcels or pairs of hi-hats. Only the name, type and size of the model are sent.

**The usual thickness of each type is a judgement**, not a finding: 1.0 mm for crashes, 1.3 for rides, 1.25 for hi-hats,
0.65 for splashes and 0.9 for chinas. The name of the model ("Medium Thin") or the maker's page corrects it. Bells,
gongs and effects differ too much, so without a published or an own weight theirs stays unknown.

**One request serves the scan and the form.** `POST /api/weight-suggestions` is asked as soon as the model is named
completely, and again when it changes. After a scan the search starts ahead, so that the answer is usually there. The
server remembers it for a day in its memory. Without the web or an AI key, the estimate goes without step 2 and says so.

**The owner approves it with the cymbal**, or changes it. It is saved with the source "estimated". A weight that was read
in the photos or typed is never replaced, and the server refuses an estimate for a cymbal that was weighed.

**Customers never see a weight that was not measured**, neither in the shop nor in the text of a listing. The text used
to state it as a fact.

## Consequences

- Every new model costs one search, with at most six queries.
- An estimate counts apart in the drawers, never against a limit, and helps with the balance when a place is suggested.
- The page of a weighed cymbal shows how far off the estimate would have been. It never searches the web.
- The pages are shown before the registration, but not kept with the cymbal.
- A hi-hat is estimated as one cymbal. A pair that is registered as one has to be corrected.
- Texts of listings that were written before keep their weight until they are written again.
