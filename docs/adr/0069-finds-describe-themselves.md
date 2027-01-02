# 69. The profit estimate reads the listing itself

Status: accepted, 2027-01-02. Changes [ADR 0068](0068-profit-before-buying.md), where the owner had to name the cymbal.

## Context

The owner doesn't want to fill in a form for each find, only to correct what is wrong, typed or spoken.

What eBay's API licence allows was looked at again on 2027-01-02, through search results, because eBay refuses automated
readers of the page itself. This is our reading and not legal advice. Training an AI with eBay's content is forbidden.
Putting content into an AI needs written consent for "Restricted APIs", described as those about market trends, pricing,
sales volumes, user behaviour and generated content. Whether Browse is one of them is not certain. Its rule on pricing
items listed on eBay, noted in ADR 0056, still stands. The owner was told that the keys could be withdrawn, was offered
to have the photos read by an AI as well, and chose the details only.

## Decision

**"Estimate profit" asks eBay for the item again and reads it by fixed rules** (`CymbalReading`): the title, the
seller's details such as brand, model and size, and the seller's words about the condition. Makers, series and model
words come from lists in the code. Only a series that is on no list is taken as the seller filled it in, if it looks
like a name. Nothing read is stored by `marketwatch`.

**If the cymbal is named completely, the estimate starts at once.** Pressing the button is the owner's request for it,
and for the search of the web, which is still made once a month for each model. Several cymbals in one listing, or a
missing series, stop it, and the page asks for that alone.

**No photo, title, description, price or link goes to an AI.** What does go is the resulting name of the cymbal, with
its size, type and condition, and the owner's note.

**A note corrects it.** It can be spoken, as in a scan. The AI returns only what the note changes, the rest stays, and
the estimate is worked out again. The note and the recording are not kept.

**Damage that the seller mentions is shown and counted**, unless it is denied ("no cracks"). Nothing is taken off the
price for it, since nothing tells how much.

## Consequences

- What only the photos show stays unseen, and the page says to look at them.
- New series have to be added to the list, or come from the seller's details or a note.
- With eBay's written consent, photos could be read as well (`allowsAi`).
