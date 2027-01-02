# 66. Each cymbal of Gear Scout shows what it costs delivered in Mexico

Status: accepted, 2027-01-02. Builds on [ADR 0055](0055-gear-scout.md), [ADR 0056](0056-ebay-for-gear-scout.md) and
[ADR 0044](0044-estimated-weights.md). Issue [#138](https://github.com/DanielFuzzy/fuzz-tienda/issues/138)

## Context

The price on eBay says little about what a cymbal costs the owner. It is bought on eBay, sent to Estafeta's address in
Laredo, Texas, and imported with Estafeta Members to the owner's own address in Mexico. On the way come Texas sales tax,
Estafeta's fee with the delivery in Mexico, the Mexican import tax and IVA on the fee.

The rates come from [Estafeta Members](https://www.estafetamembers.com/), checked against 11 quotes of its own calculator
in December 2026. Two things are not confirmed: whether sales tax also applies to the shipping, and whether the import
tax follows the country of manufacture or the country the cymbal is sent from. Estafeta Members is for personal use and
excludes resale; whether that covers the intended use is open.
[What we know about it](../estafeta-members.md) has the quotes, its limits and the open questions.

A find knows its title, price and shipping, but not its type, diameter or where it was made. eBay's shipping is for the
place that the search asked for, which was Mexico until now, and checking a find again asked for no place at all.

## Decision

**The quote is plain code of `marketwatch`.** `ImportQuote` takes the price, the shipping to Laredo, the weight, the box
and the country of manufacture, all in US dollars, and gives each part and the total. It knows no framework and no AI.
The rates live in `EstafetaRates`, with the month they were checked, so that a change of rate is a change of one file.

- Weight that counts: the larger of the real weight and length × width × height in cm / 5000.
- Fee: $10 for goods up to $50, else $15, and $1 for each kilo above 2, part-kilos rounded up. Delivery in Mexico is
  included.
- Import tax on the price alone, never on the shipping: from the United States or Canada 0% up to $50, 17% up to $117,
  19% above; from anywhere else 33.5%. When the country of manufacture is not known, the country it is sent from counts:
  Estafeta's table goes by "procedencia", and its calculator uses 17% and 19% without asking for an origin. When it is
  known to be made elsewhere 33.5% stays, as the careful reading, since the table also names the trade agreement. The page
  says how much more it would be (changed 2027-01-02; until then an unknown country counted as 33.5% above $50).
- IVA: 16% of the fee. Texas sales tax: 8.25% of the price and the shipping, as the example of #138 assumes.
- Above $1,000, over 70 kg, longer than 2.70 m or with a girth (the longest side and twice each other side) over 5 m
  there is no total: the page says to ask Estafeta.
- Each part is rounded to cents, and the total is their sum.

**What the quote is built from, and from where.**

- Diameter and type are read from the title (20", 18 in, 46 cm, "Dark Crash 18"), else from the size and model of the
  search that found it. Several sizes in one title give none. Without a diameter there is no total and the page asks for
  it.
- The country of manufacture is read from the title when it says "made in", and the owner's answer wins over it.
- The box is the diameter and 5 cm, square, and 8 cm high, as the owner decided. We read "diameter + 5 cm" as 5 cm in
  all, which is closest to the 55 × 55 cm of the example.
- The weight is the likely one of `CymbalWeights` (ADR 0044), called through the collection's API. Hi-hats count as a
  pair unless the title says top, bottom or single. Without a type there is no estimate and the box decides, which it
  does for nearly every cymbal anyway.
- Prices in another currency are converted with `CurrentRates` of the day. Without a rate there is no total. The total
  is also shown in pesos, as an approximation.
- **Only eBay's shipping to Laredo counts.** Each listing now remembers where its shipping was asked for. A cost for any
  other place is unknown: the total then says "without shipping" and never counts it as free.

**Cymbal searches ask for Laredo.** New cymbal searches start with `US` / `78041`, and checking a cymbal again sends
that place to eBay (`X-EBAY-C-ENDUSERCTX`), which eBay needs for calculated shipping. This also finds sellers that don't
ship to Mexico. Other equipment keeps the place its search asked for. **Existing searches that ship to `MX` are left as
they are**: their finds say the shipping is for another place, and "Check it again" asks eBay for Laredo. The owner can
change a search to `US` / `78041` at any time.

**The owner corrects, and the total follows.** Diameter, weight, box and country of manufacture can be given for each
find, and an empty field is estimated again. These are the owner's own data, in their own table, so they stay when
eBay's content is removed after seven days.

**How this fits ADR 0056.** The quote is worked out when a page asks, from eBay's content as it is then, and it is never
stored. It is shown only together with that content: when the content is hidden or removed, so is the quote. It is not
a price suggestion and nothing reads it for prices, valuations or an AI. Reading the title for a size and estimating a
weight is plain code on our own server. Saving the total with a purchase is a later pull request.

**Every step can be checked on a page of its own.** `/scout/finds/{id}` shows how the cymbal travels, each line of the
calculation with the formula and the rates it used, Estafeta's limits, what to check before buying and what the
calculation assumes. The rates come with every quote, so the page shows what the server used, never a copy of its own.
Every find links to it, and a find of a search for percussion or other equipment counts as a cymbal when its title says
so. `/scout/quote` works out any cymbal described by hand with the same rules, and stores nothing.

**This is the first time `marketwatch` uses other contexts**, and only through their API: `collection.api.CymbalWeights`
and `currency.api.CurrentRates`. Neither refers back, so there is no cycle. A find is still never a `CymbalAsset`.

## Consequences

- A total is only as good as eBay's shipping to Laredo, the weight estimate and the rates. Estimated parts are marked.
- Should Estafeta change its rates, or the open questions of #138 be answered otherwise, `EstafetaRates` changes, with
  its date.
- A page of finds calls the weight estimate once per model and size, and reads the rate of the day from memory.
- Sales tax on the shipping, the 5 cm of the box and the import tax by country of manufacture are our reading until
  Estafeta confirms them.
