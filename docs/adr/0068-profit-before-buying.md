# 68. What a find would earn is estimated before it is bought

Status: accepted, 2027-01-02, changed by [ADR 0069](0069-finds-describe-themselves.md): the listing is read, and the owner only
corrects it. Builds on [ADR 0048](0048-an-approved-price-before-registration.md),
[ADR 0057](0057-what-is-a-good-deal.md) and [ADR 0066](0066-delivered-in-mexico.md). Issue
[#84](https://github.com/DanielFuzzy/fuzz-tienda/issues/84)

## Context

Gear Scout says what a cymbal costs delivered in Mexico, and the vault suggests what a cymbal sells for in Mexico. The
owner wants both together, to decide whether buying pays.

eBay's licence, as read in [ADR 0056](0056-ebay-for-gear-scout.md), forbids using its content to suggest or model prices
of items listed on eBay, and may forbid sending it to an AI. The search for used prices in Mexico uses an AI.

## Decision

**"Estimate profit" works out the selling price as for a cymbal before registration**, under the id of the find. The same
rules, evidence and searches apply, so there is no second way to a price.

**The owner names the cymbal.** The form starts with a model of the vault's own catalog if its whole name stands in the
title, or else with only the size and the type that Gear Scout read. Nothing is searched before the owner sends the form.
No title, price, photo or link of the listing goes into the price, to the AI, or into the stored estimate.

**The cost stays out of the estimate.** It is subtracted from the price when shown
(`GET /api/pricing/markets/{market}/profit`), and nothing is stored. Another bid or a corrected weight therefore changes
the profit at once, and never the price.

**Looking is free.** `GET /api/draft-prices/{id}` shows what is known and starts nothing. Only sending the form can start
a search, once a month for each model, or the owner's press on "Search the web again".

**What is uncertain is said.** The profit is shown at the low, the recommended and the high price, after the costs of
selling as far as the owner entered them. Missing costs, missing shipping and a running auction are named. It is not an
approval of a price: registering the cymbal asks for one as always.

## Not done

Finds are not sorted or filtered by profit, since that would need a model and a paid search for each of them.
