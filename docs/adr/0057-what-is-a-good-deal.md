# 57. The owner teaches Gear Scout what a good deal is

Status: accepted, 2026-12-31. Builds on [ADR 0055](0055-gear-scout.md) and [ADR 0056](0056-ebay-for-gear-scout.md). Issue
[#106](https://github.com/DanielFuzzy/fuzz-tienda/issues/106)

## Context

A search brings in hundreds of finds, and most are not worth buying. The owner wants to judge them, have a second filter
learn from that, and in the end have only the really good ones bought.

Two things stand in the way of doing this directly. This is our reading of search results and press reports of eBay's
terms on 2026-12-31, not of the full texts, and not legal advice:

- eBay's API licence is reported to forbid using its content to train algorithms, run machine learning or train AI
  systems. ADR 0056 already sends no eBay content to an AI.
- eBay's User Agreement, since February 2026, is reported to forbid automated flows that place orders without human
  review, unless eBay gave its permission.

Also, the content of an eBay find is removed after seven days, so a bare "good" would soon refer to nothing.

## Decision

**A verdict is the owner's own data.** It says good deal or not, with reasons from a fixed list, and optionally what the
item is in the owner's words and the most the owner would pay. Nothing is filled in from the listing, and the page asks
not to copy it. So a verdict may be kept and learned from after the content is gone.

**One press judges.** A good deal is saved, which also keeps it checked; anything else is dismissed. Contacted and
purchased finds keep their state. The reasons can follow and are optional. Judging again replaces the verdict, the list
of decisions grows only when the owner changes sides, and bringing a find back removes its verdict.

**The next filter is made of rules, not of a trained model.** The owner's verdicts, reasons and own purchases and sales are
the evidence from which rules are suggested, such as the most to pay for a model and size, or words to leave out. An AI may
help to write them from that evidence only. The owner approves each rule, and plain code applies them to new finds, with
the reason shown. This is not built yet. An AI reads listings only for a provider whose policy allows it (`allowsAi`),
which for eBay needs its written consent.

**Buying stays with the owner, who hears of a good find at once.** The last step planned is an email when a new find passes
the approved rules. It names the owner's rule and links to the find in Gear Scout, and holds none of the listing, because
the licence allows eBay's content in the application only. The owner opens it and buys on the marketplace. The email
needs an account to send from (#35) and searches that run more often than every few hours. This is not built yet either.

## Consequences

- Reasons are optional, so some verdicts teach little. The page shows how many there are.
- A rule can only be as good as the owner's words: a verdict without an item says nothing about a model.
- Should eBay give written consent, only its data policy and a new step for the AI change.
