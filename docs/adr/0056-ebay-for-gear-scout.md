# 56. eBay is the first source of Gear Scout

Status: accepted, 2026-12-31. Builds on [ADR 0055](0055-gear-scout.md). Issue
[#106](https://github.com/DanielFuzzy/fuzz-tienda/issues/106)

## Context

eBay has the most used equipment from the United States, and an official search interface, the Browse API. What its
pages said on 2026-12-30 (our reading, not legal advice, to be read again before production):

- The Buy APIs in production are "intended for eBay partners only": an application through the eBay Partner Network,
  a review and contracts. The sandbox is open to anyone with a developer account.
- An application token (client credentials) is enough, so no eBay account of the owner is connected.
- By default 5,000 calls a day, and at most 10,000 items in one result set.
- The licence (8.1) allows listings to be shown in the application only, at most six hours older than on eBay, and the
  application has to say how old they are. Section 9 forbids using eBay content to suggest or model prices of items
  listed on eBay. Some APIs may not send content to an AI without eBay's written consent; whether Browse is one of them
  was not clear. Seller photos are eBay content and may not be republished.
- Not read in full: the whole licence, including its rules on keeping price history.

## Decision

**`EbayBrowseProvider` uses `item_summary/search` and `item`**, with the scope `https://api.ebay.com/oauth/api_scope`.
Sandbox and production have their own keys and addresses; the sandbox is the default. Keys come from
`CYMBAL_EBAY_CLIENT_ID` and `CYMBAL_EBAY_CLIENT_SECRET` and are never shown, logged or sent anywhere but to eBay.

**What eBay can use directly:** keywords, price range with its currency, item location, delivery country and postal code
(also sent as the buyer's place, so that shipping costs are for Mexico), buying formats, and an eBay category number when
the owner gives one. Brand, model, size and the kind of equipment become words of the search. Condition is a list of
eBay's numbers: new and open box are exact, but most used instruments are just "Used", so a grade such as *very good* is
approximated and the owner judges. Results come newest first, 100 a page, two pages a run unless set otherwise, and a run
stops at a page with nothing new.

**A search on eBay's website can be pasted as a link.** The browser reads its address and fills in the form; eBay is not
asked, and nothing is saved before the owner does it. Filters that a search here can't have are named. What the location
numbers in such an address mean is not documented by eBay, so the region is shown and can be changed. A region is a
setting of the eBay source, because other marketplaces divide the world differently.

**What is kept:** no price history (snapshots are off for eBay), content hidden after six hours until checked again,
and content removed seven days after an offer was last seen. Seven days is our cautious choice, not a number from the
licence. Pictures are shown from eBay's own address, never copied, so the
security policy of the pages allows pictures, and nothing else, from `i.ebayimg.com`. Addresses are kept only when they are https on eBay's
own domains, and pictures only from eBay's picture host. No eBay content goes to an AI, to valuations (#15) or to the
price assistant (#84). Seller names are not stored.

**Errors say only our own words** and eBay's error numbers. A refused token is renewed once. Too many calls and outages
are tried again by the outbox; refused keys and requests fail at once. At most 4,000 calls a day are made, below eBay's
5,000.

## Consequences

- Until eBay approves production access, Gear Scout finds only sandbox listings.
- An eBay category number is the only way to filter by category exactly; without it the word of the kind is searched.
- A listing whose grade eBay doesn't know comes in, and the owner decides.
