# 55. Gear Scout looks for equipment to buy

Status: accepted, 2026-12-31. Issue [#106](https://github.com/DanielFuzzy/fuzz-tienda/issues/106)

## Context

The owner buys used equipment on outside marketplaces and wants a researcher that keeps looking: saved searches that
run on their own, finds gathered in one place, and decisions kept. eBay comes first, but Reverb, shops with an
authorized feed and other places should follow without a rewrite. Cymbals are only one kind of equipment among many.

Three things stay apart: **discovery** finds what the owner might buy (this ADR), **purchase sources** import what the
owner already bought (#34, #57), and **selling destinations** publish the owner's own cymbals (#17, ADR 0019).

## Decision

**A new context, `marketwatch`**, called Gear Scout on the pages. It owns search definitions, their subscriptions,
runs, offers with their sightings and snapshots, and the owner's reviews and decisions. It refers to no other context:
a find is never a `CymbalAsset`, and a guitar never has to look like a cymbal. Equipment has its own list of kinds
(`EquipmentCategory`), from cymbals and drums to microphones, interfaces, keyboards and synthesizers.

**A search is the same everywhere; a subscription is one marketplace.** A definition holds the criteria in common words:
kind, keywords, brand, model, size, minimum condition, prices with their currency, where the item is, where it has to go,
and the buying formats. Each subscription assigns it to one provider and marketplace, with settings only that provider
understands, its own schedule (every 1 to 23 hours, or daily at a time of its own zone) and its own state. At most five
subscriptions per search.

**Each provider says what it can do.** A `DiscoveryProvider` describes its marketplaces, capabilities (search, pages,
asking about one item again, reporting its quota), the settings it takes, its limits and its data policy. For every
criterion it reports *supported*, *approximated* (for example searched as words) or *unsupported*, and the pages show it.
Nothing pretends: results are checked again here, so an approximated criterion never brings in what clearly breaks it
(a price above the range in the same currency, a worse grade, another country). A field the provider doesn't give stays
empty; a shop has no seller and no auction.

**The schedule lives in the database, and the outbox does the work.** A small step every 30 seconds takes at most 20 due
subscriptions with `for update skip locked`, writes a run for each and hands it to the outbox in the same transaction,
then moves the subscription to its next time. After a restart whatever was due is still due; two instances never take
the same subscription; a unique index allows one open run per subscription, so *Run now* and the schedule never double.
A run calls the provider outside any transaction and stores each page in its own. Busy or unreachable providers make
the outbox try again with its growing pauses; refused keys or requests fail at once. After the fifth attempt the run
fails and the subscription counts its failures in a row. Each provider has its own queue entry, so one failing provider
doesn't hold up another. Calls are counted per provider and day, and a run stops at the provider's daily limit.

**Keys stay in the environment.** Like every other key of the vault, provider keys are variables of the server. The
pages show only whether they are set and which names are missing, and a test calls the provider without showing
anything secret. There is no encrypted store yet; #34 may add one later and Gear Scout can move to it. A provider whose
keys are missing is never called: its subscriptions keep their times and show *not configured*.

**An offer belongs to its provider.** Provider, marketplace and the provider's own id identify it, so two providers never
share an offer, however alike their titles are. Seeing an offer again updates it and records which subscription saw it;
it is new only once. Price and availability are kept as snapshots only where the provider allows a history.

**The owner's decisions are kept apart.** A review holds the current state (new, saved, contacted, purchased,
dismissed) and a note; every decision is also kept as it was, with its reason. Seeing an offer again never changes the
review, so a dismissed offer stays dismissed until the owner restores it.

**Each provider's terms are followed in code.** The data policy says how old shown content may be, how long it may be
kept after an offer was last seen, whether a history may be kept, and whether content may go to an AI or be used for
prices. Content older than the freshness limit is hidden until it is checked again; saved and contacted offers are
checked again on their own, as far as the calls of the day allow. Content past its retention is removed, while the
identity and the owner's decisions stay. No provider content goes to an AI, to valuations (#15) or to the price
assistant (#84) unless its policy allows it.

**Nothing is bought.** Marking an offer as purchased only records it and announces `OpportunityPurchased` in the API of
the module, for whoever wants to offer the owner a next step that fits the kind of equipment. Nothing is registered,
bid, offered, paid or written to a seller.

## Consequences

- Three more scheduled steps, so the scheduling pool has three more threads.
- The first concrete provider comes separately, with its own documentation of terms.
- Approximated criteria mean that some results are only as good as the words of the listing.
- Without an encrypted store, changing keys means changing the variables of the server and restarting.
