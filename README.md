# CYMBAL VAULT

A digital vault for a physical cymbal collection. Every cymbal has its own permanent record, even
when two of them are the same model. The repository is called `fuzz-tienda` for historical reasons.

## What works today

- Accounts for clients and admins, with an email and a password or with Google. The owner adds admins. Clients see only the shop and their own account.
- **Emails of the shop**, in Spanish and English: welcome, confirming the email, a forgotten or changed password, a new admin and a deleted account. Those about orders too: received, paid, shipped, and a notice to the shop. Off until the mail service is set up, see [Deployment](docs/deployment.md#emails); the page Emails shows them all.
- **Paying online** on Stripe's own page, from the cart: every purchase is an order with its payment and shipment, on the page Orders for admins and under My orders for clients. Off until Stripe is set up, see [Deployment](docs/deployment.md#paying-online).
- **A shop window at `/catalogo`**, which visitors also get at the bare address, without an account: search, or lift the lid of a display case with everything that
  stands in the real ones, mixed or sorted. Quiet drums play while it is open, and can be switched off. Filters by brand, size, type, price and more, a page for each cymbal, and buttons for
  WhatsApp and Messenger. Each cymbal shows the price you approved and the wear and damage you approved. Where it is kept and what it cost stays private.
- Catalog of manufacturers and cymbal models.
- Registering, editing, archiving and restoring individual cymbals.
- Dated, append-only condition assessments with recorded damage.
- QR labels: generate and print them, or link preprinted ones by scanning with the camera, a photo or
  typing. Labels can be replaced, unassigned, lost, found and retired.
  A label that is visible in the photos of a new cymbal is found and assigned when the cymbal is registered.
- The two flight cases as they are: eight columns each, drawn from what is stored, with loads, a suggested
  column for every cymbal, and a log of what was put in, moved, taken out and returned.
- Other storage units with ordered stacks and limits, suggested places with reasons, confirmed moves and the
  history of where each cymbal has been.
- Photos, inspection pictures and recordings, uploaded straight to private S3 storage. Pictures get
  three WebP versions in the background; originals stay untouched. Photos that are upside down are turned by the
  writing on the cymbal, and the vault asks when it is not certain.
- **Photoshoots**: the real cymbal of your photos in a studio room, on a stand drawn to fit the angle of the photo. Only the
  empty room can be painted by an AI. The vault says when a better angle is missing. You approve every picture, and visitors see it once you publish it.
- **How it sounds**: record each cymbal in the browser or upload a file. Silence is cut and the volume evened out in a
  copy, and visitors hear what you approve, with a stick that strikes the cymbal. The sound library shows what is
  still missing.
- Acquisitions with the original currency, receipts and screenshots, and totals in a currency you choose,
  converted at the rate of the day of purchase.
- **Home**: the two flight cases with what is in them, and the buttons **Scan cymbals** and **Scan QR**. The menu has
  Home, Collection and On their way, with the number of cymbals to come. Everything else is behind the three dots.
- **Scan cymbals**: one button for one cymbal or many. Choose the photos, and OpenAI (or Claude) finds out which
  cymbals they show and reads their details. You approve them one by one, or send one back with a note, while the
  others are still being read. Nothing enters the collection before that. Needs an API key.
- **A note for the whole scan**, optional, before it starts: what the photos don't show. Type it, or press the
  microphone and say it in Spanish or English. Speaking needs OpenAI.
- **The weight by itself**: stated on the web for that model, or else calculated from material, thickness and size. It
  is filled in with its accuracy and only needs your approval. It always counts as an estimate until you weigh it.
- **Places for all of them**, planned together, with a checklist that leads you through putting them away.
- **Forward the email of a purchase**, and it becomes a draft to review. Needs a free account with a mail
  service, see [Deployment](docs/deployment.md#purchases-by-email).
- Dated estimates of what each cymbal is worth, with comparable listings, their history, and a
  comparison with what you paid.
- What each cymbal was really sold for, with the costs of selling, beside every price that was asked.
- A suggested price for each market, from your sales and the prices you enter, with its reasons. You decide.
- Profit, margin and markup of each cymbal, for Mexico and the United States apart, and the lowest price that reaches your
  target.
- Listings for Facebook Marketplace, written from what is recorded, as a file that ZapLister imports.
- **Gear Scout**: saved searches for any musical equipment, not only cymbals, that run on their own schedule on outside
  marketplaces, with the finds in one inbox and your decisions kept, also which
  finds are good deals and why. eBay is the first source, off until its keys are set,
  see [Deployment](docs/deployment.md#gear-scout). Nothing is bought or registered from a find.
  Searches for cymbals set stands, bags and other things aside under **Filtered out**, where you can bring them back.
  Each search can also have your own words to leave out.
  **Only cymbals** leaves only what is surely one, on every list.
  Each cymbal shows what it costs **delivered in Mexico** through Estafeta Members, with eBay's shipping to Laredo,
  Texas sales tax, Estafeta's fee, the import tax and IVA, in dollars and about the same in pesos. What is estimated
  is marked, and you can correct the diameter, weight, box and country of manufacture. **See every step** opens a page
  with each line of the calculation, its formula and Estafeta's limits, to check it before buying.
  **Estimate profit** works out what it would sell for in Mexico and what that leaves. It reads the listing itself, and
  you correct it with a typed or spoken note.
  **Set my own price** keeps the selling price that you know instead, and lists your earlier sales that are like the
  find. It asks no AI.
  **Make an offer** suggests an amount, shows the cost and profit at that price and copies it for eBay. You send it
  there yourself, and note here whether it waits, was accepted or not.
- **Offers on the price**: where the shop switches it on, signed-in clients propose their own price for a used cymbal
  that can be bought. Admins accept it, decline it or name a price of their own on the page Offers, and clients see
  the answer under My offers. Off at first. The checkout charges the agreed price.
- English and Spanish, switched at once with the flags at the top.
- Search and filters, a cymbal profile, and a dashboard with counts and cost.

The app has **not been deployed** yet. It is ready for Railway, with a
[prompt for its agent](docs/railway-agent-prompt.md), see [Deployment and operation](docs/deployment.md) and the [roadmap](docs/roadmap.md).

## Run it locally

You need JDK 25 or newer, Node 24 and Docker.

```sh
docker compose up -d --wait                                            # PostgreSQL, S3 stand-in, libvips, FFmpeg

cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev    # http://localhost:8080
cd frontend && npm ci && npm start                                     # http://localhost:4200
```

Open http://localhost:4200 and sign in as `owner` with `vault-dev`. Those credentials exist only in
the `dev` profile.

- Health: http://localhost:8080/actuator/health (also `/liveness` and `/readiness`)
- API documentation, once signed in: http://localhost:8080/swagger-ui/index.html

### Trying the camera

Browsers offer the camera only on `localhost` and on https addresses. A phone therefore needs the app
behind https; a photo of the code works everywhere. Generated labels contain `CYMBAL_PUBLIC_URL`,
which is `http://localhost:4200` in development, so don't stick development labels on cymbals.

## Check it

| | Backend (`backend/`) | Frontend (`frontend/`) |
|---|---|---|
| Tests | `./mvnw verify` | `npm test -- --watch=false` |
| Fast tests, no Docker | `./mvnw test` | |
| Lint and format | `./mvnw spotless:check` | `npm run lint && npm run format:check` |
| Build | `./mvnw package` | `npm run build` |

End-to-end tests run a real browser against the production image:

```sh
# Adds a stand-in for OpenAI, and leaves test cymbals behind. With -p and the port variables from
# .env.example it runs beside your own copy.
docker compose -f compose.yaml -f e2e/compose.yaml --profile app up --build --wait     # http://localhost:8080
cd e2e && npm ci && npx playwright install chromium && npm test
```

`./mvnw spotless:apply` and `npm run format` fix formatting. The integration tests start their own
PostgreSQL, S3 stand-in and libvips with Testcontainers. With Colima, tell it where Docker is:

```sh
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

## Configuration

Outside the `dev` profile everything comes from environment variables, listed in
[.env.example](.env.example). The backend stops at startup if a required one is missing.

The accounts and keys there are placeholders. These issues track replacing them:
[AI key](https://github.com/DanielFuzzy/fuzz-tienda/issues/6), [S3 bucket](https://github.com/DanielFuzzy/fuzz-tienda/issues/7), [database](https://github.com/DanielFuzzy/fuzz-tienda/issues/8), [owner account](https://github.com/DanielFuzzy/fuzz-tienda/issues/9) and
[public address](https://github.com/DanielFuzzy/fuzz-tienda/issues/10). Only the AI key is optional.
[Hosting](https://github.com/DanielFuzzy/fuzz-tienda/issues/11) and the
[exchange rate service](https://github.com/DanielFuzzy/fuzz-tienda/issues/12) have issues too, as does a
[source of market prices](https://github.com/DanielFuzzy/fuzz-tienda/issues/15) and the
[service that receives purchase emails](https://github.com/DanielFuzzy/fuzz-tienda/issues/35).

### Turning on "Scan cymbals"

Create an API key at OpenAI, with a spending limit. For the image from `docker compose --profile app`, put
it in a file named `.env` in this folder, which Git ignores, and start the app again:

```sh
CYMBAL_AI_API_KEY=your-key
```

```sh
docker compose --profile app up --build --detach --wait
```

With `spring-boot:run`, set the variable in your shell instead. `CYMBAL_AI_PROVIDER=claude` switches to
Anthropic, with a key from there, and `CYMBAL_AI_MODEL` chooses another model. The same OpenAI key turns speech
into text. With Claude, notes are typed.

## Documentation

- [Architecture](docs/architecture.md)
- [Deployment and operation](docs/deployment.md)
- [Media storage and AWS setup](docs/media-storage.md)
- [Estafeta Members: fees, import tax and open questions](docs/estafeta-members.md)
- [Roadmap and open decisions](docs/roadmap.md)
- [Decision records](docs/adr)
