# Estafeta Members: what we know

Background for anyone who works on the **delivered cost** in Gear Scout. It sums up the public site
[estafetamembers.com](https://www.estafetamembers.com/) in our own words, as read on 2027-01-01 without an account.
It is not customs or legal advice. Amounts are in US dollars.

## Start here

- **Built:** every cymbal in Gear Scout shows what it costs delivered in Mexico (#138, pull requests #139 to #143).
- **Why it works this way:** [ADR 0066](adr/0066-delivered-in-mexico.md).
- **Rates in use:** `EstafetaRates` in `marketwatch/domain`. The code decides, this page explains. When a rate changes,
  change both, with the date.
- **Calculation:** `ImportQuote`, with `DeliveredCosts` for the weight, the exchange rate and the owner's corrections.
  Tests: `ImportQuoteTest`, `DeliveredCostsTest`, `ScoutApiIT`.
- **Pages:** `/scout/finds/{id}` shows each step of a find, `/scout/quote` works out any cymbal by hand.
- **After buying:** `/imports/{id}` follows the purchase to the vault and keeps the quote next to what was really paid
  ([ADR 0067](adr/0067-follow-an-import.md)).

## The service

Estafeta gives the client an address in Laredo, Texas. The client buys on eBay and has it sent there. Estafeta imports
the package and delivers it to the client in Mexico.

1. The seller sends the package to Laredo. The buyer pays that shipping.
2. Estafeta weighs, measures and opens it, and compares it with the eBay receipt. This takes 1 to 2 working days.
3. The client pays the fee and the import tax with PayPal.
4. Estafeta clears customs and delivers, 2 to 5 working days after the border. All of it takes about two weeks.

### After buying, step by step

| Step | Who acts | What happens | Money |
|---|---|---|---|
| Bought | Owner | Pays on ebay.com, with the Laredo address | 1. To eBay: price, shipping, Texas sales tax |
| Sent | Seller | Sends it with the client number on the label, best with the eBay receipt inside | |
| In Laredo | Estafeta | Tells by email or SMS, with an operation number. Opens, measures and weighs it | |
| Receipt, only if asked | Owner | Answers Estafeta's email with the eBay receipt | |
| Charged | Estafeta | Sends the amounts by email | |
| Paid | Owner | Pays in US dollars with PayPal inside the Estafeta account | 2. To Estafeta: fee, import tax, IVA |
| In Mexico | Estafeta | Clears customs (pedimento T1) and hands it to its own delivery, with a tracking number | |
| Delivered | Estafeta | After a failed visit it waits 10 calendar days at a pick-up point | |

- **No email opens the process.** Estafeta writes first. The owner only answers when the receipt is missing.
- **Before the first purchase** there is a question worth sending to informes.ebay@estafeta.com, the address that the
  site gives for goods on none of its lists. The app has the text ready. The owner sends it.
- Damage or loss has to be claimed in writing within 24 working hours of the delivery.
- A package without the client number on its label may be destroyed or donated.

The address has this form. The client number has to be on the label. **Never put a real one in this repository.**

```
Name
5802 Bob Bullock, C1-(client number)
Laredo, Tx. 78041
```

The eBay account has to be registered in Mexico. Customs needs the RFC or CURP, full name and address of the recipient.

## What it costs

| Goods | Fee up to 2 kg | Each kilo above |
|---|---|---|
| Up to $50 | $10 | $1 |
| $50.01 to $1,000 | $15 | $1 |

- The fee **includes delivery in Mexico**. The site names no zones and no surcharge for remote areas.
- The larger weight counts: the real one, or length × width × height in cm / 5000.
- IVA is 16% of the fee only.
- At most 70 kg, 2.70 m long and 5 m of girth. Packages are not combined or repacked.

| Import tax on the goods | From the US or Canada | From anywhere else |
|---|---|---|
| Up to $50 | 0% | 33.5% |
| $50.01 to $117 | 17% | 33.5% |
| Above $117 | 19% | 33.5% |

Estafeta doesn't include what eBay adds: the shipping to Laredo and Texas sales tax, 8.25% for 78041.

### Quotes of its own calculator

Useful as test cases. None includes the price of the goods.

| Goods | Weight that counts | Fee | Import tax | IVA | Total |
|---|---|---|---|---|---|
| $40 | 1 kg | 10.00 | 0.00 | 1.60 | **11.60** |
| $50 | 2 kg | 10.00 | 0.00 | 1.60 | **11.60** |
| 2 × $40 | 1 kg | 15.00 | 13.60 | 2.40 | **31.00** |
| $100 | 1 kg | 15.00 | 17.00 | 2.40 | **34.40** |
| $200 | 5 kg | 18.00 | 38.00 | 2.88 | **58.88** |
| $300, 55 × 55 × 10 cm | 6.05 kg | 20.00 | 57.00 | 3.20 | **80.20** |
| $500 | 3 kg | 16.00 | 95.00 | 2.56 | **113.56** |

- **IVA also applies up to $50.** The help says that such orders pay none, but the calculator charged 16% of the fee
  at $40 and at $50. This answers what #143 left open: the quote is right to count it.
- Part-kilos round up. Only the quote with 6.05 kg shows this.
- The calculator never asks where goods come from and always uses the rates for the US and Canada. For a cymbal made
  elsewhere it is too low.

## eBay's own page about Estafeta

eBay's help still has [a page about Estafeta](https://www.ebay.com/cdp/help/freight/estafeta), read on 2027-01-02. It
describes Estafeta as a choice at eBay's checkout. **The owner says that this integration no longer exists** and that the
rest of the page holds. What it adds or confirms:

- It was for items up to $50 and 2 kg with the duties inside the fee. That fits the 0% up to $50 above, and says nothing
  about dearer cymbals. It names no percentages and no fee.
- Customs takes 24 to 48 working hours, and the delivery after it 2 to 5 working days. Customs wants each item opened.
- After a second failed delivery the package waits ten days.
- It gives five working days to claim. The terms of Estafeta Members give 24 working hours, and those count here.

## Limits that matter here

- **Personal use only.** The terms exclude commercial purposes, and reselling in Mexico is a reason to end the contract.
- **Above $1,000** it is a formal import, quoted case by case.
- **Only eBay purchases** get these fees. Others cost more.
- A receipt with the market value is always needed. Goods declared too low are refused.
- No returns after the import, and before it only to addresses in the US.
- Cymbals and other instruments are on none of its lists, neither allowed nor forbidden.
- After 15 days in Laredo, storage costs $0.50 a day. After 30 days without an answer a package may be destroyed.

## Where the site contradicts itself

What we follow is our judgement, by date and by what the calculator does.

| Topic | One page | Another | We follow |
|---|---|---|---|
| Import tax | Help: 16% | Prices and calculator: 17%, 19%, 33.5% | Prices |
| IVA up to $50 | Help: none | Calculator: 16% of the fee | Calculator |
| Import tax up to $50, made elsewhere | Help: none | Prices: 33.5% | 33.5% when known to be made elsewhere, 0% when not known and sent from the US or Canada |
| Import tax above $50, maker's country not known | Prices: by "procedencia", with T-MEC named | Calculator: 17% or 19%, never asks | 17% or 19% when sent from the US or Canada |
| Exactly $50 | Help: below $50 | Prices and calculator: up to $50 | Up to $50 |
| Highest value | Prices: up to $2,500 | Terms: up to $1,000 | $1,000 |

## Questions for Estafeta

Its address for questions is on the site. Until it answers, these are assumptions:

- [ ] Do the terms cover the intended use, or is a business service needed? That would have other rates.
- [ ] Does the import tax follow the country of manufacture, or the country the package is sent from?
- [ ] Does the $50 limit look at the price of the goods only, or also at eBay's shipping? The help speaks of the "total
      cost of the operation". The quote uses the price only.
- [ ] Can cymbals be imported without a permit?

Not about Estafeta, but open too: whether Texas sales tax also applies to the shipping. The quote assumes that it does.

## Checking the rates again

1. Compare the prices page and the notices on the home page with the tables above. Some notices are only pictures.
2. Repeat the quotes above in the calculator, one at a time. Several at once in one session fail.
3. Change `EstafetaRates` with its `CHECKED` month, this page, and ADR 0066 if a rule changed.

Texts and pictures of the site belong to Estafeta and eBay, so no copies of them are kept here.
