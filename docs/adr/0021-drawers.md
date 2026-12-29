# 21. Two drawers with eight columns

Status: accepted, 2026-12-26. Continues [ADR 0007](0007-storage.md). Partly replaced by
[ADR 0044](0044-estimated-weights.md): how a weight is estimated

## Context

The owner keeps the cymbals in two equal flight cases. Each has eight padded bays, and the cymbals stand in them
on their edge, one behind the other. The stacks of ADR 0007 describe cymbals that lie on each other, from bottom
to top. The app should show the real cases, suggest a bay and remember what was done.

## Decision

**A model of its own.** `StorageDrawer` has exactly eight `StorageCompartment`s, C1 to C8 from left to right as
seen from the front. Their order goes from front to back. There are exactly two drawers. The migration creates
them, and the database refuses to delete them.

**Stacks stay as they are.** Bottom to top does not say anything about front to back, so nothing is converted.
Bags, racks and shelves keep their page under "Other storage". A cymbal still has one open placement at most, in
a stack or in a drawer, and the same unique index guarantees it.

**Only confirmed facts are stored.** A recommendation changes nothing. The owner puts the cymbal somewhere and
then confirms. No other cymbal is ever moved by the app; it names those that have to be put aside. Each command
carries the version of the drawer, so an outdated page cannot overwrite a newer state.

**Movements are a log that only grows.** Placed, moved, reordered, taken out, returned, left the collection. A
cymbal that is out remembers its place, and "returned" puts it back there.

**A weight has a source.** Measured, estimated or not stated. Weights from before this change are "not stated",
and what AI reads is an estimate. Only measured weights are compared with limits. Everything else is counted and
named beside the sum, and a weight is never derived from a diameter.

**Limits are the owner's values.** A drawer starts with 300 kg, marked as not verified. Columns start without
limits for weight, number or diameter. An eighth of the drawer's limit is not assumed for a column. Known limits
are enforced, unknown ones are named as unknown.

### How a place is chosen

`DrawerAdvisor` leaves out the columns that would break a limit and says why. Every other one gets a penalty for
each consideration, between 0 and 1, multiplied by a weight. The lowest sum wins, and equal sums go to the first
column, so the same situation always gives the same answer.

| Consideration | Setting | Weight | Penalty |
|---|---|---|---|
| Zone | `zone` | 4 | Large cymbals (19″ and more) belong outside, small ones (under 15″) in the middle |
| Crowding | `crowding` | 3 | Cymbals already in the column |
| Sides | `sides` | 2 | Difference between C1 to C4 and C5 to C8 afterwards |
| Column | `column` | 2 | Load of the column afterwards, against the heaviest one |
| Drawers | `drawers` | 2 | Share of the load this drawer would carry, against its limit |
| Mirror | `mirror` | 1 | Difference to the column at the same distance from the other end |
| Access | `access` | 1 | Cymbals to put aside, and small ones hidden behind large ones |

The weights can be changed with `cymbal-vault.storage-advisor.*`, for example
`CYMBALVAULT_STORAGEADVISOR_ZONE=5`. If a weight is missing anywhere, the balance is judged by the number of
cymbals, and the advice says so. If moving one cymbal would help, the page suggests it. That is optional.

### Colours

With a limit, a column is medium above 60 % and high above 85 %. Without one it is compared with the average
measured load of the used columns in its drawer: medium above 110 %, high above 150 %. For a whole drawer it is
70 % and 90 % of its limit. The word always stands beside the colour. **Colours and advice are not a statement
about safety**, and the page says that too.

### The picture

The empty case is a picture (`frontend/public/case/empty.webp`), made from the concept the owner approved: its
cymbals, labels and selection were removed and the padding behind them restored. Everything in it is placed from
the stored state: each cymbal in its column, in its order and at its relative size, with the level of its column.
The cymbals are rendered pictures from four angles in three shades of metal. The shade follows from the id and
only tells neighbours apart. It says nothing about the finish of the real cymbal. Every column is a button for mouse,
touch and keyboard. On phones a row of eight larger buttons is added. Cymbals are drawn to scale with each other,
but the case itself is not to scale because its dimensions are unknown. Without a limit, the bar of a column shows
its part of the weight in the drawer, and says so.

## Consequences

- The zones and weights are assumptions. They should be reviewed with experience from the real cases.
- The picture follows the description and the approved concept. It has not been compared with photos of the cases.
- A third drawer or another number of columns needs a migration and a new drawing. That is intended.
- Existing cymbals start without a place in the drawers and without a measured weight.
