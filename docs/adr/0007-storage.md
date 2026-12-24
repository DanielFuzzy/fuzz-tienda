# 7. Storage: confirmed moves, calculated advice, one aggregate per unit

Status: accepted, 2026-12-24

## Context

Storage mirrors a physical situation that the software cannot see. Cymbals lie in ordered stacks, and
limits span a stack (count, diameter, type) or the whole unit (weight). The owner's cases have not
been measured yet.

## Decision

- A storage unit is one aggregate with its stacks and their bottom-to-top order.
- Recommendations are calculated on request and store nothing, so there is no
  `CymbalPlacementRecommended` event. Only a move the owner confirms changes the data.
- A confirmation carries the version of the unit the owner was looking at. If the stack has changed
  since, the move is refused, because the position would mean something else.
- Limits the owner configured are enforced. Size order is only advice: a larger cymbal on a smaller
  one is allowed and explained.
- The advice weighs size order first, then how many cymbals must be lifted, then how closely the
  stack matches the diameter. The weights are constants in `PlacementAdvisor`.
- Archiving a cymbal frees its place, in the same transaction, through the `CymbalArchived` event.
- This module stores its aggregate with plain SQL instead of JPA. Every save must raise the version of
  the unit, even when only its contents changed, and history rows are opened and closed by comparing
  before and after. Both are explicit in SQL and awkward with mapped collections.

## Consequences

History has one row per stay in a stack; reordering inside a stack is not recorded. Removed units
and stacks are hidden but kept, because history refers to them. A cymbal without a recorded weight
cannot be checked against a weight limit, and the advice says so. Capacity is a number of cymbals;
stack height is not modelled, since cymbals have no recorded height.
