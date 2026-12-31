# 63. One-time shop purchases through Stripe Checkout

Status: accepted as the implementation direction, 2026-12-31. Builds on [ADR 0058](0058-client-and-admin-accounts.md),
[ADR 0059](0059-favorites-and-cart.md) and [ADR 0060](0060-emails-of-the-shop.md).

## Context

The public shop already lets signed-in clients keep favorites and a cart. The cart stores only cymbal IDs; prices,
product descriptions and purchase availability are read from the showroom. Its checkout button currently says that
online payment is coming.

There is no order or payment module yet. The existing `shopping` module is the cart, `sales` owns what is offered for
sale, `showroom` presents the public catalogue, and `email` already has the order email types. The repository is a
Spring Boot modular monolith: one deployable application and one PostgreSQL database, with bounded contexts separated
by package/API boundaries.

The shop needs a simple way to charge for the one-off physical cymbals in a customer's cart without building a payment
form or handling card data.

## Decision

### 1. Use Stripe-hosted Checkout Sessions

- Use **Stripe Checkout Sessions API** in one-time `payment` mode.
- The customer reviews the cart in Fuzz Tienda, presses **Proceed to checkout**, and is redirected to the
  Stripe-hosted checkout page. Stripe collects payment details. The customer returns to the Fuzz Tienda success or
  cancel page.
- Do not build Stripe Elements, Payment Element, a custom card form, or any UI that reads or stores card numbers, CVCs
  or expiry dates.
- Do not create permanent Stripe Products/Prices for each physical cymbal. These are one-off inventory items with
  changing availability and asking prices. Build the Checkout Session line items from the current server-side order
  snapshot using per-session price data.
- Do not use reusable Stripe Payment Links for the cart. A Payment Link is suitable for a fixed/reusable item or
  offer, not a different cart assembled by each customer.
- Use the official Stripe Java SDK behind a server-side adapter. Pin its version in Maven; keep the SDK and Stripe
  credentials out of the Angular application.

The Checkout Sessions API is Stripe's recommended API for new web checkout integrations. The hosted page means the
application never receives card details. See the Stripe references at the end of this ADR.

### 2. Keep Stripe external, but do not create another service

- Keep the deployment exactly as it is: **one Spring Boot application, one PostgreSQL database, one Angular
  application**. Do not add a Stripe microservice, another container, a separate server, another database, or a new
  frontend application.
- Add a small `orders` bounded context inside the existing Spring Boot application. It owns durable customer orders,
  immutable order-line snapshots, payment state and the relationship to a Stripe Checkout Session.
- Keep `shopping` responsible for favorites and cart membership. Do not put Stripe calls, order status or payment
  state into `shopping`.
- Put Stripe API calls and webhook parsing in an infrastructure adapter of `orders`. The order domain and application
  layer must not depend on Stripe SDK types. Use a narrow payment-gateway port so business logic can be tested without
  contacting Stripe.
- Follow the existing module layout: `orders/api`, `orders/domain`, `orders/application`, `orders/infrastructure`,
  `orders/presentation`. Follow `ArchitectureTest`; modules must communicate through their `api` packages, not by
  reading another module's tables or calling its application classes directly.

This is a module in the existing monolith, not a microservice.

### 3. Build an order from the customer's saved cart

- Add an authenticated customer endpoint such as `POST /api/me/checkout`. Both `CLIENT` and `ADMIN` accounts may buy.
  An anonymous visitor must sign in first, consistent with ADR 0059.
- The endpoint takes no prices, product names, quantities, discounts or totals from the browser. It obtains the
  current account ID from `access.api.SignedInAccounts`, reads that account's cart through a `shopping.api` contract,
  and resolves every item from an authoritative server-side showroom/sales/pricing contract.
- The cart holds unique cymbals, not quantity-based stock. Every order line has quantity `1`.
- At checkout time, re-check that every item is still publicly shown, is `AVAILABLE_FOR_PURCHASE`, has an exact
  current asking price and is not already reserved by another active order. The current offer/listing price wins where
  one exists; otherwise use the owner's approved selling price, following the current showroom rule.
- Store a snapshot of the item name/model, cymbal ID, exact unit price, currency and any buyer-facing
  picture/reference needed for the order. Later edits to the catalogue or asking price must not change an existing
  order.
- Never charge an approximate currency conversion. The English shop may display a converted USD amount for
  orientation, but that conversion is not an asking price. Charge the exact underlying amount and currency returned by
  the authoritative server-side price source. Show the actual charge currency clearly before redirecting to Stripe.
- A single Stripe Checkout Session must have one currency. If the cart contains multiple currencies, reject checkout
  with a clear explanation; do not silently convert prices or sum different currencies. The existing cart already
  avoids presenting a total when currencies are mixed.
- If any cart item is no longer purchasable or has no exact price, do not silently omit it from a charge. Return a
  useful error identifying the items the customer must remove or resolve before trying again.
- Use integer minor units when building Stripe line items; test rounding and currency handling explicitly.

### 4. Protect one-off inventory from double sale

A cymbal is an individual physical item. Two customers must not successfully pay for the same cymbal.

- Reserve all order items atomically before creating the Stripe Checkout Session. The reservation must be owned by the
  internal order and have an expiry aligned with the Checkout Session expiry.
- Implement reservation, sale confirmation and release through an API owned by the appropriate inventory/sales module.
  Do not write directly into another module's schema.
- If any item cannot be reserved, reserve none and return a conflict to the customer.
- When the Stripe session is paid, mark the reserved cymbals sold exactly once.
- If session creation fails, release the reservation and leave the customer's cart intact.
- If the session expires or an asynchronous payment fails, release the reservation and keep the cart intact.
- If the customer returns through the cancel URL, do not assume payment was cancelled or release the reservation
  merely because of the browser redirect. The Stripe session may still be open. Reuse the active pending session/order
  when the customer tries again, rather than creating duplicate open sessions. Release only after a verified provider
  event or a safe server-side expiry action.

### 5. Create a durable order before asking Stripe to collect payment

The `orders` context owns at least:

- A human-readable unique order number and internal UUID.
- The owning account ID and a snapshot of the customer's confirmed contact email/name.
- Order lines with item IDs and immutable names, amounts, currencies and quantities.
- Item subtotal, currency, shipping amount (nullable until actually known), tax amount (only when actually
  calculated), and final amount actually sent to Stripe.
- Order state, payment state, timestamps, Stripe Checkout Session ID and Stripe PaymentIntent ID when available.
- Checkout expiry and shipping/delivery details collected for this order.
- A record of processed Stripe webhook event IDs (unique) or an equivalent idempotency mechanism.

Create and persist the pending order/reservations in a database transaction. Make the external Stripe call outside a
long-running database transaction. Use a stable Stripe idempotency key based on the internal order ID. Persist the
returned Checkout Session ID and URL. If the provider call fails, mark the pending checkout appropriately and release
its reservation in a compensating transaction.

Do not rely on a successful browser redirect to mark an order paid.

### 6. Verify Stripe webhooks and make fulfillment idempotent

- Add a narrowly scoped public endpoint such as `POST /api/payments/stripe/webhook`.
- Verify the `Stripe-Signature` header against the **raw, unmodified request body** using
  `CYMBAL_STRIPE_WEBHOOK_SECRET`. Do not accept unsigned events. Exempt only this endpoint from CSRF because Stripe
  cannot send the application's CSRF token; keep normal authentication and CSRF protection on customer/admin
  endpoints.
- Process at least these Checkout events:
  - `checkout.session.completed`: inspect `payment_status`. Mark paid only when Stripe says it is paid. If the session
    completed while a delayed payment is still pending, keep the order awaiting payment.
  - `checkout.session.async_payment_succeeded`: mark the order paid and fulfill it.
  - `checkout.session.async_payment_failed`: mark the payment failed and release the reserved items.
  - `checkout.session.expired`: expire the pending order and release the reserved items.
- Match the event to the internal order using the server-created session reference/metadata, then verify the Stripe
  session ID, amount and currency against the stored order. Do not trust values sent by the browser.
- Store processed event IDs and enforce one-way, valid state transitions. Repeated delivery of the same event,
  out-of-order events, or concurrent webhook deliveries must not send duplicate emails, clear unrelated cart entries,
  sell an item twice or change a paid order back to pending.
- The success page may display “payment received” only after asking Fuzz Tienda for the order's server-side state. It
  must not treat the query-string session ID or the redirect itself as proof of payment.
- The customer can see only their own orders. An admin can see orders across customers.

### 7. Use the existing order email module

`email.api.ShopEmail` already defines `OrderPlaced`, `PaymentReceived`, `OrderShipped`, `OrderCancelled` and
`NewOrder`; `ShopEmails` is the contract to use. Do not create a second email sender or send order emails directly
from the Stripe adapter.

- Send the order-received email with the correct paid/pending wording.
- Send the payment-received email when a delayed payment later succeeds.
- Notify the shop inbox about a successfully paid order.
- Ensure each notification is emitted once, after the order transaction commits. Use the existing
  outbox/background-work pattern where appropriate; webhook handling must remain safe to retry.
- Use the customer's stored language (`es` or `en`).
- Build order links from `CYMBAL_PUBLIC_URL`; never put signed media URLs, secrets or private notes in email links.
- The existing issue [#119](https://github.com/DanielFuzzy/fuzz-tienda/issues/119) covers setting up the Resend
  sender/domain. This integration should use the existing `email` module and make it clear when order emails are not
  configured.

### 8. Minimal customer and owner experience

Customer:

- Replace the current “Paying online is coming soon” action on `/catalogo/carrito` with a real checkout action.
- Show an accurate order summary and actual charge currency before redirecting.
- Disable checkout while the request is in flight and prevent accidental duplicate submissions.
- On return, show a pending/paid/failed result based on the internal order status, not the URL alone.
- Keep the cart intact until payment is confirmed. After payment, remove only the cymbal IDs belonging to that paid
  order, not items the customer added later.
- Give the customer a small order detail/history view so they can revisit the confirmation and their orders.

Owner:

- Add a minimal owner-only **Orders** page/list and order detail. Show order number, payment/order state, customer
  contact, item snapshots, actual amount/currency, delivery address, and timestamps.
- Allow the owner to record shipment details (carrier, tracking number and tracking URL) and trigger the existing
  `OrderShipped` email.
- Do not build a large ERP, warehouse, shipping-label or refund-management system in this phase. Refunds can initially
  be handled in the Stripe Dashboard; the order must not falsely claim that a refund happened unless it has been
  confirmed.
- The `NewOrder.adminLink` email field must point to the real order detail route.

### 9. Shipping and tax are explicit business rules, not guesses

The current app does not have a customer shipping-rate engine or tax calculation. The email model already allows
shipping to be `null` while it is not known and an empty address for pickup.

- Do not invent a shipping fee, promise free shipping, or accept destinations the shop cannot serve.
- Keep the shipping amount nullable until an actual policy/rate is selected. Before live mode, the owner must decide
  supported shipping countries/regions and whether the customer pays a configured rate, pickup is available, or
  shipping is confirmed separately.
- If the first release charges only the item subtotal and confirms shipping separately, the cart/Stripe handoff must
  say so clearly before payment; never make it look as though delivery is included for free.
- Do not claim taxes are calculated or included unless the owner has configured and tested the applicable tax rules.
  Stripe Tax is out of scope for the first implementation unless explicitly approved.
- Keep these settings/configuration isolated so the shipping policy can be added without rewriting the Stripe adapter.

The code may be implemented and tested in Stripe test mode before the shipping/tax decision is made. Do not enable
live payments until these business rules and the customer-facing text are approved.

### 10. Settings and deployment

Add optional server-only settings, documented in `.env.example` and `docs/deployment.md`:

- `CYMBAL_STRIPE_SECRET_KEY` — Stripe test or live secret key, never exposed to Angular.
- `CYMBAL_STRIPE_WEBHOOK_SECRET` — signing secret for the configured webhook endpoint, distinct from the API key.
- Any narrowly required checkout policy settings (for example allowed shipping countries) must have safe defaults and
  be documented.

Stripe must be off when its settings are absent. Do not add Stripe credentials to `RequiredSettings.REQUIRED`, because
the shop must still start when checkout is not configured. Never commit keys, webhook secrets, live test values or
customer data.

Use test-mode keys first. Document how to register the webhook endpoint and test it locally with Stripe CLI forwarding
to the local endpoint. Live mode is an explicit deployment step after end-to-end verification and shipping/tax
decisions.

### 11. How it was built

Decisions that the direction above left open:

- **Test keys work for admins only.** The shop is public, and any made-up card "pays" in Stripe's test mode. A
  customer would get a real cymbal marked as sold for nothing. Orders made with test keys are marked as tests.
- **Live keys need `CYMBAL_CHECKOUT_LIVE=true`** as well. Until the owner has decided on shipping and taxes, live
  keys alone do nothing. Turning it off later stops new payments, while open ones still end properly.
- **Shipping is not charged.** The cart, Stripe's page and the emails say that it is not included and will be agreed
  on. `CYMBAL_CHECKOUT_COUNTRIES` says where the shop sends to; only with it does Stripe ask for an address.
- **`sales` owns the holds** (`sales.hold`, `CheckoutHolds`), because it owns what is for sale. While a cymbal is
  held it shows as reserved, and the owner can't record another sale of it.
- **One open payment per account, for one hour.** The same cart goes on with the same page. For another cart, the old
  page is closed at Stripe first; if it was paid a moment ago, that order counts and nothing is charged again.
- **Another amount or currency than asked for** is never taken as paid. The order is marked for the owner and its
  cymbals stay held. If a cymbal is gone when a payment arrives, the order is paid and marked, to be refunded.
- **Tax** is off unless `CYMBAL_CHECKOUT_TAX` is set, decided by the owner after the first version. Prices include it, so
  what is charged stays the price of the shop and the check of the amount stays the same. Stripe Tax works it out from
  the address, and the order keeps the result. A result of zero is shown to the owner as a warning, because that is what
  Stripe answers when the shop's registration is missing.
- **Refunds and disputes** are handled in Stripe, and the order shows them. An announcement only says that something
  changed: the application then asks Stripe for all refunds and disputes of that payment, so the order of announcements
  doesn't matter. Only refunds that succeeded count, and one that fails later is taken back. The cymbals stay sold.
- **An agreed price** ([ADR 0061](0061-price-offers.md)) is charged to the client who has it, unless the price asked is
  lower by then. The offer is closed as bought once the order is paid. An agreed price doesn't reserve the cymbal: until
  the client pays, others can still buy it at the price asked.
- **Lost announcements** are made up for by asking Stripe about payments whose time is over, every minute.
- **Currencies:** MXN, USD, EUR, CAD and GBP, which Stripe counts in hundredths. Adaptive Pricing is off, so that
  Stripe doesn't convert either.
- **A deleted account** leaves its paid orders with the contact of the customer, because the shop needs them for its
  books. Orders that were never paid forget who it was.
- The module has no `api` package yet, because no other module needs anything from it.

## Not in scope for the first release

- A new payment microservice or another deployable.
- A custom card form, Stripe Elements or Payment Element.
- Subscriptions, recurring billing, Stripe Connect, marketplaces or splitting payments.
- Saved cards/customer portal, coupons, promotions, gift cards or partial payments.
- Automatic tax calculation or a full shipping-rate/label integration.
- In-app refund initiation, chargeback management or automatic return processing.
- Charging approximate converted display prices or mixing currencies in one Checkout Session.

## Done when

- [ ] A signed-in client can start checkout from their current cart.
- [ ] The frontend sends no authoritative prices, totals, names or availability. The backend resolves the live items
  and exact amounts.
- [ ] Stripe hosts the payment page; card details never pass through Fuzz Tienda.
- [ ] Every order is persisted before redirect and has a unique Stripe idempotency key/session association.
- [ ] Mixed-currency, stale, reserved, unavailable or unpriced carts cannot be charged silently.
- [ ] Concurrent checkouts cannot sell the same unique cymbal twice.
- [ ] A successful verified webhook marks the order paid, marks its items sold, clears only those items from that
  customer's cart and sends the appropriate existing order emails once.
- [ ] Expired/failed sessions release their reservations and do not clear the cart.
- [ ] Invalid webhook signatures are rejected; duplicate webhook events are harmless.
- [ ] A browser redirect alone never marks an order paid.
- [ ] A customer cannot read another customer's order; admins can review and ship orders.
- [ ] Checkout is disabled when Stripe settings are absent and uses test mode for integration tests.
- [ ] Every new UI text exists in Spanish and English.
- [ ] Backend tests, frontend tests, integration tests and the existing architecture tests pass.
- [ ] `.env.example`, deployment documentation, architecture documentation and README are updated to describe the
  implemented feature and the setup steps.

## References

- [Stripe Checkout for web](https://docs.stripe.com/checkout/quickstart)
- [Stripe Checkout Sessions API](https://docs.stripe.com/api/checkout/sessions)
- [Fulfill Checkout payments](https://docs.stripe.com/checkout/fulfillment)
- [Verify webhook signatures](https://docs.stripe.com/webhooks/signature)
- [Stripe API keys and secret handling](https://docs.stripe.com/keys)
- [Fuzz Tienda issue #119 — order email setup](https://github.com/DanielFuzzy/fuzz-tienda/issues/119)
