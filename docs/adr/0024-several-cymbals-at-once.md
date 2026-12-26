# 24. Several cymbals at once, and one plan for their places

Status: accepted, 2026-12-26. Continues [ADR 0013](0013-scan-a-cymbal.md) and [ADR 0021](0021-drawers.md)

## Context

The owner often gets several cymbals together. Registering them one by one means finding a place for each as if the
others did not exist, so that the first ones take the places the later ones need. The owner wants to review seven
cymbals, see seven places, register all seven, and then put them away with a list in hand.

## Decision

**A batch is only the way in.** `PhotoBatch` sorts photos into groups. The AI may suggest them, each with its
reason and how sure it is, and the owner corrects and confirms them. Every group then becomes an ordinary draft, so
each cymbal is reviewed like any other. It all works without an AI, too.

**The group's id stays.** Group, draft and planned place share one id. Repeating a request finds what is already
done and never registers a cymbal twice.

**Checking and registering are two steps.** What the owner has checked is kept as a sheet. A sheet that was changed
afterwards has to be checked again before it can be registered.

**Each cymbal is registered in a transaction of its own.** If one of seven fails, six stay registered with their
places, and only the seventh is tried again.

**The places are found by rules, never by the AI.** `BatchPlanner` belongs to `storage` and measures every place
exactly like `DrawerAdvisor`. It adds up the cost of all cymbals of the batch while they stand there together, and
lowers the sum by moving, swapping and making room, within the owner's limits. The same situation always gives the
same plan. It is a search with a fixed budget, so for a large batch a slightly better plan may exist. Cymbals that already stand in the drawers are never moved.

**A plan is not storage.** `PlacementPlan` has tables of its own. Loads, limits, search and movements know nothing of
it. Only when the owner confirms that a cymbal stands there does the ordinary, recorded placement happen. One,
several or all can be confirmed. Storing a cymbal elsewhere also ticks it off.

**It is calculated again only when something changed.** The plan keeps a fingerprint of the limits, the drawers and
the batch. Registering a cymbal or putting it in its planned place does not change it. Places the owner has chosen
and registered cymbals keep theirs while a batch changes. Otherwise the page says that something has changed and
leaves the decision to the owner.

**The states** are DRAFT, READY, AWAITING_PHYSICAL_PLACEMENT, PARTIALLY_CONFIRMED, COMPLETED and CANCELLED. They
follow from the cymbals. "Registration completed" would always be the same moment as "awaiting placement", and a
new calculation replaces the proposal in the same plan, so neither that state nor "superseded" exists.

**An unknown weight is never zero.** It is counted and shown apart, with a warning that the real load is higher.
Estimates are marked and never checked against a limit. The limit of a drawer stays the owner's approximate value,
not a safety rating.

## Consequences

- A batch has at most 80 photos and 24 cymbals, and a cymbal at most 12 photos to begin with.
- Asking the AI to sort sends all photos of the batch in one request. Reading the details is one more request for
  each cymbal. The owner starts both.
- Something that is still on its way is registered with the batch, but gets its place when it arrives.
- Receipts are added to each cymbal, not to the batch.
