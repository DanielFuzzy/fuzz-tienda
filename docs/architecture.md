# Architecture

CYMBAL VAULT is a modular monolith: one Spring Boot deployable and one PostgreSQL database, divided
into bounded contexts that could be extracted later. The Angular frontend talks to it over REST.

```
Browser ── Angular ── /api ── Spring Boot ── PostgreSQL
   │                           │
   └── signed links ── S3 ─────┤
                               ├─ access       accounts, admins, sign-in, sessions, CSRF, browser policy
                               ├─ webapp       serves the built frontend in production
                               ├─ collection   manufacturers, models, cymbals, condition
                               ├─ identity     QR labels
                               ├─ storage      drawers, units, stacks, moves
                               ├─ media        photos, recordings, evidence, picture processing
                               ├─ acquisition  purchases, conversions, listing pages
                               ├─ currency     reporting currency, exchange rates
                               ├─ aiingestion  drafts, suggestions, review
                               ├─ valuation    dated estimates, comparison with cost
                               ├─ studio       studio pictures from photos, review ── cutout (own service)
                               ├─ sounds       recordings of single cymbals, their preparation and approval
                               ├─ sales        listings, files for ZapLister
                               ├─ pricing      costs, profit and targets for each market
                               ├─ showroom     the public collection, read-only
                               ├─ gifts        gifts that visitors can find, claims
                               ├─ shopping     favorites and the cart of each account
                               ├─ orders       purchases in the shop, paid on Stripe's page
                               ├─ bargaining   price offers of clients on used cymbals, answers
                               ├─ marketwatch  Gear Scout: searches on outside marketplaces, finds, decisions
                               ├─ imports      what was bought on eBay, on its way through Laredo
                               ├─ email        the emails that the shop sends, through Resend
                               └─ shared       kernel: events, outbox, errors, clock, API problems
```

## Bounded contexts

| Context | Package | Owns | State |
|---|---|---|---|
| Collection | `collection` | Manufacturer, CymbalModel, CymbalAsset, ConditionAssessment | Built |
| Identity and QR | `identity` | QrLabel, its origin, lifecycle and assignment | Built |
| Storage | `storage` | StorageDrawer with its columns, StorageUnit with its stacks, placements, movements, recommendations, PlacementPlan | Built |
| Media | `media` | MediaAsset, its variants, uploads and processing | Built |
| Acquisition | `acquisition` | Purchases in their original currency, conversions | Built |
| Currency | `currency` | Reporting currency, archive of exchange rates | Built |
| AI ingestion | `aiingestion` | IngestionSession with its proposals and their review, PhotoBatch, ReceivedEmail | Built |
| Valuation | `valuation` | Dated estimates with their evidence, conversions | Built, without realized sales |
| Studio | `studio` | StudioPhoto with its measurements and reviews, Background, Composition, the logo, Scene, Photoshoot with its shots | Built, without recognising the view by AI |
| Sounds | `sounds` | Category and its use for each type, Recording with its takes | Built |
| Sales | `sales` | MarketplaceListing with its history, the setup for ZapLister | Built, publishing stays in ZapLister |
| Pricing | `pricing` | Expense, MarketRules, MarketPrice, PriceDraft, PriceSuggestion and PriceDecision | Built, with research for Mexico only |
| Showroom | `showroom` | Nothing. Puts together what visitors may see | Built |
| Gifts | `gifts` | Campaign with its placement in the public cases, Claim | Built |
| Shopping | `shopping` | The favorites and the cart of each account, as ids of cymbals | Built |
| Orders | `orders` | CustomerOrder with what was bought, its payment and shipment, the announcements of Stripe | Built, without shipping rates. Stripe works out taxes, off at first. Refunds are made in Stripe and shown here |
| Bargaining | `bargaining` | PriceOffer with its answer, OfferRules, cymbals with a fixed price | Built, off at first |
| Imports | `imports` | ImportJourney with its steps, the quote and what was really paid | Built, every step is confirmed by hand |
| Gear Scout | `marketwatch` | SearchDefinition, SearchSubscription, SearchExecution, DiscoveredOffer with sightings and snapshots, Review and Decision | Built, providers come one by one |

Packages for planned contexts do not exist yet. Each arrives with its first working feature.
`access`, `email` and `webapp` are technical, not business contexts. In production one image holds everything,
see [ADR 0012](adr/0012-deployment.md).

## Inside a module

```
<module>/api             events and contracts other modules may use
<module>/domain          aggregates, value objects, repository ports; plain Java
<module>/application     use cases (commands) and query ports with their views
<module>/infrastructure  JPA and SQL adapters
<module>/presentation    REST controllers, request records, validation
```

`ArchitectureTest` enforces these rules for every module, including future ones:

- `domain` and `api` depend on nothing but Java and other `domain` or `api` types.
- `application` knows no adapter, web or persistence type. Spring's `@Service` and
  `@Transactional` are allowed there.
- `presentation` never reaches `infrastructure`.
- A module uses another one only through its `api` package, without cycles.

In the database each context owns a schema (`collection`, `identity`, `storage`, `media`,
`acquisition`, `currency`, `aiingestion`, `valuation`, `studio`, `sounds`, `sales`, `gifts`, `shopping`, `bargaining`, `orders`, `marketwatch`, `imports`), the outbox lives in `messaging` and sessions in
`access`. Foreign keys never cross schemas; other contexts keep the plain UUID.

## The collection model

- **CymbalModel** is catalog information, such as "Paiste 2002 18-inch Crash". Manufacturer, line,
  name and diameter identify it.
- **CymbalAsset** is one physical cymbal with a permanent UUID. Weight, year, serial number and
  markings belong to it, not to the model. It is archived with a reason, never deleted.
- **WeightEstimate** is a range from weighed cymbals, published weights or a calculation. It never replaces a
  measurement. See [ADR 0044](adr/0044-estimated-weights.md).
- **ConditionAssessment** is a dated observation. The current condition is the most recent by
  assessment date. Neither the application nor the database allows changing one; a mistake is
  corrected with a new assessment.

## QR labels

- A **QrLabel** is a physical label, generated by the vault or preprinted by someone else. Both kinds
  share one lifecycle: available, assigned, lost, retired. Retired is final.
- The payload is stored exactly as the code contains it and never changes. Its SHA-256 is the unique
  lookup key, so one code is one label.
- A cymbal has at most one label, and a label at most one cymbal. Unique indexes back both rules
  when requests race. Replacing a label records what happened to the old one, in one transaction.
- Generated labels contain `<public address>/q/<code>`, with 80 random bits. A phone camera opens
  that address, and the profile appears after sign-in.
- Scanning an assigned label opens the page of its cymbal, which begins with where it is now. The place is asked
  from `storage` each time and never kept with the label. A free or unknown code can be linked right after the scan,
  always with a confirmation.
- Preprinted codes are recognised only by scanning inside the app. Their content is shown as text
  and never opened, so there is no redirect to abuse.
- `identity` checks and names cymbals through `CymbalDirectory` in the `collection` API.
- A label that is visible in the photos of a new cymbal is read from the original pictures and assigned in the same
  transaction as the registration. `media` keeps which codes a photo shows, and `aiingestion` asks the owner whenever
  it is not clear which cymbal they belong to. See [ADR 0036](adr/0036-labels-in-registration-photos.md).
- An archived cymbal keeps its label, so a scan still finds its record. It cannot get a new one.

See [ADR 0006](adr/0006-qr-labels.md).

## Storage

- A **StorageUnit** is a case, bag, rack or shelf. It owns its **stacks**, each with its cymbals from
  bottom to top, and guards their limits.
- A **placement** is one stay of a cymbal in a stack. A cymbal has at most one open placement, which
  a unique index also guarantees. Closed ones are its storage history.
- `PlacementAdvisor` ranks possible places and gives its reasons. It changes nothing; the owner moves
  the cymbal and then confirms.

- The two **StorageDrawer**s are the owner's flight cases, with eight **StorageCompartment**s each. Their
  cymbals stand from front to back. `DrawerAdvisor` ranks all sixteen columns, and every confirmed step
  goes into a log of movements.

- A **PlacementPlan** proposes places for all cymbals of a batch together. `BatchPlanner` finds them with the
  measure of the `DrawerAdvisor`. Nothing of a plan counts as stored until the owner confirms it.

See [ADR 0007](adr/0007-storage.md), [ADR 0021](adr/0021-drawers.md) and
[ADR 0024](adr/0024-several-cymbals-at-once.md).

## Media

1. The browser asks for permission to upload, and sends the file straight to S3.
2. The backend checks size and content, copies the file to its final place and marks it uploaded. In
   the same transaction it puts the picture into the outbox. Recordings are ready at once.
3. A photo of a cymbal is first compared with itself turned by 180 degrees. Only a certain answer turns it, and
   the owner has the last word. Everything after this uses the corrected picture. See
   [ADR 0037](adr/0037-photo-orientation.md).
4. The worker makes the three WebP versions, reads each one back, stores them and marks the picture
   ready. If the picture is damaged it is marked failed, with its original safe.

Photos, inspection pictures and recordings are kept apart. The main photo is the one chosen last, or
the first one, and never an inspection picture. Signed links are secrets: they are never logged.

See [ADR 0008](adr/0008-media.md) and [Media storage](media-storage.md).

## Studio

- A **StudioPhoto** is the way of one photo towards a studio picture. Its photo is never changed.
- `CymbalCutter` is the port to the service in the folder `cutout`, which returns a mask, a preview and
  measurements. The work runs through the heavy queue of the outbox.
- The main photo of a cymbal is cut out without being asked. If its outline is beyond doubt, it counts as the
  front and the cases show it. Everything else waits for the owner, who says what a photo shows.
- A **Background** is a photo of a real place with the kinds of pictures it suits, a scale and the limits for small
  differences. Backgrounds can be switched off, but their file never changes.
- A **Composition** is one picture with everything it was made with. It never changes, so the picture can be made
  again from the same cut-out.
- `PictureComposer` puts the cymbal in front of the background. After the owner's approval, the result joins
  the pictures of the cymbal through `StudioPictures` in the `media` API.

See [ADR 0016](adr/0016-studio-pictures.md), [ADR 0017](adr/0017-cut-out-service.md),
[ADR 0018](adr/0018-finished-studio-pictures.md) and [ADR 0031](adr/0031-background-library.md).

## The public collection

- `gifts` answers below `/api/showroom/gifts` as well. Finding one is the only thing visitors can change. Whoever gives a
  piece away locks the campaign first and counts the claims, see [ADR 0027](adr/0027-gifts-to-find-in-the-cases.md).
- `showroom` answers `GET /api/showroom/**`. With the gifts, that is the only data that needs no sign-in. It reads through `StoredCymbalPresence`,
  `CymbalShowcase`, `SaleOffers`, `ApprovedPrices`, `CymbalFaces` and `ShowroomPhotos`, which leave out everything private.
  The approved price and the damage of the latest assessment are public, see [ADR 0050](adr/0050-approved-price-and-damage-in-the-shop.md).
- Pictures are passed on by the application, so no signed link or key of the bucket gets out.
- A **face** is the cymbal alone, cut out of the owner's photo with the accepted mask. The storage page shows the
  same faces when the owner looks into a column.

- Only what stands in the two flight cases is public. Where it stands never leaves `storage`. The one case that
  visitors see is set up by the browser, mixed or sorted.

See [ADR 0023](adr/0023-looking-into-a-column-and-the-public-collection.md) and
[ADR 0026](adr/0026-a-shop-window-for-the-two-cases.md) and
[ADR 0028](adr/0028-one-mixed-case.md).

## Favorites and the cart

- Every account has two lists in `shopping`: favorites and the cart. Each holds ids of cymbals and when they were
  added, nothing else. Pictures, prices and availability come from the showroom each time.
- `/api/me/favorites` and `/api/me/cart` are for the account of the session only. `access` names that account
  through `SignedInAccounts` and announces a deleted one with `AccountDeleted`, which empties both lists.
- Visitors who tap the heart or the cart are asked to sign in, and the tap is applied once they are back.

See [ADR 0059](adr/0059-favorites-and-cart.md).

## Orders and paying

- `POST /api/me/checkout` turns the cart of the session into an order. The browser sends nothing else: what can be
  bought and for how much comes from `showroom.api.ShopItems` and, for an agreed price, `bargaining.api.AgreedPrices`. One order has one currency and is never converted.
- `sales` keeps a hold on every cymbal of an open payment, so that nobody else can pay for it and the owner can't
  record a sale. Two transactions surround the call to Stripe; none waits for it.
- Stripe shows the payment page and tells the outcome to `POST /api/payments/stripe/webhook`, the only public
  address of the module. Its signature covers the raw body. An order is paid only by that, or by asking Stripe
  itself, never because the browser came back. Each announcement counts once, and a paid order stays paid.
- Every minute, payments whose time is over are asked about at Stripe, in case an announcement got lost.
- Once paid, the cymbals are sold, leave that cart, and the emails go out through the outbox, each at most once
  per order.
- Only `infrastructure.StripeGateway` knows Stripe's library. The port is `application.PaymentGateway`.

See [ADR 0063](adr/0063-stripe-hosted-checkout.md).

## Offers on the price

- `bargaining` keeps the prices that clients propose for cymbals that can be bought, and what the shop answered:
  accepted, declined, or a price of its own that the client takes or turns down. Admins switch it on, set the lowest
  offer as a share of the price, and fix the price of single cymbals.
- It asks `showroom.api.ShopWindow` whether a cymbal can be bought and for how much, `access.api.AccountDirectory`
  who to write to, and sends its emails through `email`. A deleted account takes its offers along.
- An agreed price holds for a week, and `bargaining.api.AgreedPrices` hands it to the checkout, which
  closes the offer once it is paid.

See [ADR 0061](adr/0061-price-offers.md).

## Emails

- `email` writes every email of the shop, in Spanish and English, as HTML and as text, and hands it to Resend.
  Other modules pass it a record of `email.api.ShopEmail`; it keeps nothing and knows no other module.
- `access` sends the emails about accounts, and sets a forgotten password with a link from one. `orders` sends
  those about orders.
- Without the key and a sender, emails are only logged. Admins see them all on the page **Emails**.

See [ADR 0060](adr/0060-emails-of-the-shop.md).

## Acquisitions and currencies

- An **Acquisition** keeps what was paid, in the currency it was paid in. Unknown is not zero.
- A **Conversion** is kept beside it for each reporting currency, with rate, rate date and source. It
  never changes the acquisition, and counts only while it matches its total and date.
- `currency` finds the rate of a day through the `RateProvider` port and archives it. A new reporting
  currency or a corrected purchase puts conversions into the outbox.
- `media` stores receipts and screenshots, and checks through `AcquisitionDirectory` that the
  acquisition exists.
- A **Delivery** follows a purchase that is still on its way. Announced days can come from emails; only the
  owner says that it has arrived. `CymbalDeliveries` tells `sales` what is expected.
- Reading a listing page only suggests values, and never reaches private addresses.

See [ADR 0009](adr/0009-acquisitions-and-currencies.md) and [ADR 0022](adr/0022-for-sale-before-it-arrives.md).

## AI ingestion

- An **IngestionSession** is a draft: files, pasted text and proposals. Its files wait in a `media`
  intake until a cymbal exists.
- `CymbalAnalyst` is the port to the AI provider. An analysis runs through the outbox and stores
  proposals, nothing else.
- `OpenAiAnalyst` and `ClaudeAnalyst` implement it. A setting chooses one, and `Briefing` holds what both
  are told.
- The interface fills in what is clear or likely. A draft keeps what the owner typed.
- The owner's confirmation registers the cymbal, its purchase and the files in one transaction,
  through the `api` packages of the modules that own them.

- A **PhotoBatch** is one scan. The AI groups its photos, each group becomes a draft with the same id, and each
  draft is read, approved and registered on its own. `Approval` turns the suggestions the owner has seen into a
  record.
- The owner's note about a scan belongs to the batch and goes with every request about it.
- `SpeechTranscriber` is the port that turns speech into text. Only OpenAI has an implementation. Recordings are
  passed on and not kept.
- A forwarded email starts a draft with the same id. A signed request announces it, a worker fetches it, and
  only approved senders that passed DMARC get a draft. Everything else is listed as ignored.

See [ADR 0010](adr/0010-ai-ingestion.md), [ADR 0013](adr/0013-scan-a-cymbal.md),
[ADR 0020](adr/0020-purchases-by-email.md), [ADR 0024](adr/0024-several-cymbals-at-once.md),
[ADR 0025](adr/0025-one-button-and-a-queue.md) and [ADR 0034](adr/0034-a-note-before-the-scan.md).

## Valuation

- A **Valuation** is what one cymbal was thought to be worth on a day. It is never edited, only removed
  when it was a mistake.
- `MarketEstimator` is the port that suggests an amount from comparable listings. It saves nothing.
- What was paid comes from the `AcquisitionCosts` interface of `acquisition`.

See [ADR 0011](adr/0011-valuation.md).

## Sales

- A **MarketplaceListing** is one attempt to sell one cymbal. Only one can be active per cymbal, which the
  database enforces too. A change after the approval needs a new approval.
- Everything after "exported" is what the owner reports. The vault never claims that something was published.
- `ListingWriter` writes title and description from recorded facts, damage included. Serial number and notes
  never leave `collection`: its `CymbalDescriptions` interface doesn't have them.
- `DeliveryNote` keeps one line of the text in step with the delivery. Outdated ones are pointed out, never
  changed silently.
- A **Sale** is what a cymbal was really sold for, with or without a listing. Every price that was asked is kept beside
  it. The two are never mixed.
- `MarketplaceListingProvider` is the port to a publishing program. `ZapListerFiles` is the only adapter.

See [ADR 0019](adr/0019-selling-with-zaplister.md), [ADR 0022](adr/0022-for-sale-before-it-arrives.md) and
[ADR 0039](adr/0039-sales-and-asked-prices.md).

## Pricing

- A **Market** has one currency. Prices of one market are never compared with those of another. Only costs are
  converted, with the rate and its date shown.
- An **Expense** is what was spent on a cymbal after buying it. **MarketRules** are the usual costs of selling and the
  owner's targets, empty until they are entered.
- **Profit** is calculated, never stored. What is unknown is named, not taken for zero.

- `PriceMethod` turns the evidence of one market into a **PriceSuggestion** by fixed rules, or says that there is too
  little. The owner's **PriceDecision** is kept apart from it. Neither changes a listing.

See [ADR 0040](adr/0040-profit-in-each-market.md) and [ADR 0042](adr/0042-suggested-prices.md), changed by [ADR 0043](adr/0043-older-sales-stand-in.md).
Every new cymbal gets a suggestion through the outbox, see [ADR 0045](adr/0045-a-price-for-every-new-cymbal.md).
Sales from before the vault belong to a model, not to a cymbal, see
[ADR 0046](adr/0046-sales-from-before-the-vault.md).
Without enough prices the web is searched for used ones in Mexico, see
[ADR 0047](adr/0047-used-prices-from-the-web.md).
A **PriceDraft** gets its price before it is registered. `CymbalService` registers nothing without an approved one, which it
asks for through the port `SellingPrices`, see [ADR 0048](adr/0048-an-approved-price-before-registration.md).
With too little evidence, a price comes from the closest that is known, see
[ADR 0049](adr/0049-always-a-price-to-start-from.md).

## Gear Scout

- A **SearchDefinition** is what the owner looks for, in words of no marketplace. A **SearchSubscription** runs it on
  one provider and marketplace, with its own settings, schedule and state.
- `DiscoveryProvider` is the port to a marketplace or shop. It says which criteria it supports, approximates or can't use,
  what its terms allow with its data, and how many calls it may make a day. Results are checked against the criteria
  again before they are stored.
- `ScoutScheduler` finds due subscriptions in small batches, with `for update skip locked`, and puts a run into the
  outbox. A unique index allows one open run per subscription. Each page of results is stored in its own transaction.
- A **DiscoveredOffer** is identified by provider, marketplace and the provider's id. The owner's **Review** and
  **Decision**s are kept apart from it, so seeing an offer again never undoes a decision.
- A **Verdict** says whether the owner finds an offer a good deal, and why. It holds only the owner's own choices and words,
  so it stays after the content of the offer has to go, see [ADR 0057](adr/0057-what-is-a-good-deal.md).
- Content older than its provider allows is hidden until it is checked again, and removed after its retention. Nothing
  is bought, bid or registered.
- `CymbalScreen` sets aside what a search for cymbals brings in that is none, with fixed rules over the title and the
  category. The owner can bring a find back, see [ADR 0072](adr/0072-only-cymbals-in-cymbal-searches.md).
- A cymbal shows what it costs **delivered in Mexico**, imported through Estafeta Members: `ImportQuote` applies the
  rates of `EstafetaRates`, in one place with the month they were checked. `DeliveredCosts` works it out when a page
  asks, with `CymbalWeights` of the collection and `CurrentRates` of currency, and the owner's **QuoteCorrection**s.
  Only eBay's shipping to Laredo counts, so cymbals are checked again with that place. See
  [ADR 0066](adr/0066-delivered-in-mexico.md).

See [ADR 0055](adr/0055-gear-scout.md).

## Reads, writes and errors

Commands load an aggregate through its repository port, apply a business method, save, and publish
the events it raised. Queries skip the aggregates: `CollectionQueries` runs SQL that returns
screen-shaped views. Both use the same tables.

Edits carry the version the owner was looking at, so a stale form gets a 409 and overwrites nothing.

Failures are RFC 9457 problem details with a stable `code`: 400 for malformed input (with `errors`
per field), 404 for a missing resource, 409 for conflicts and 422 for broken business rules.

## Events

Published today: `CymbalRegistered`, `CymbalDetailsUpdated`, `ConditionAssessed`, `CymbalArchived`,
`CymbalRestored`, `QrLabelRegistered`, `QrLabelAssigned`, `QrLabelReleased`, `CymbalMoved`,
`MediaUploaded`, `MediaProcessingCompleted`, `MediaProcessingFailed`, `AcquisitionRecorded`,
`AcquisitionCorrected`, `ReportingCurrencyChanged`, `IngestionAnalysisCompleted`,
`IngestionConfirmed`, `ValuationRecorded`, `ListingCreated` and `ListingStatusChanged`. They are dispatched in-process inside the
transaction. Storage listens to `CymbalArchived` to free the place, and acquisition listens to
`ReportingCurrencyChanged` to convert totals. The others have no subscriber yet.

Work that must survive a restart goes through the transactional outbox: a use case calls
`Outbox.add` in its transaction, and an `OutboxHandler` for that topic does the work later. There are
three queues, so that none waits for another: quick work and heavy work, one entry at a time each, and work that
waits for another service, four at a time.

## Frontend

`core` holds the shell, authentication and error wording; `features/<name>` holds each business
area; `shared` holds visual parts. Components are standalone and use signals; reads go through
`httpResource`, commands through `CollectionApi`, forms are reactive.

Discs are drawn to scale against a 24-inch reference ring, so sizes compare at a glance.

Every text goes through `t`, and `shared/i18n/es.ts` must have it in Spanish, see
[ADR 0015](adr/0015-two-languages.md).
