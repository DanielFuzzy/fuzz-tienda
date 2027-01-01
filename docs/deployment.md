# Deployment and operation

**Nothing has been deployed yet.** The production image and the backups are tested on a developer's
computer and in CI. The steps for Railway and AWS follow their documentation, but have not been run.

One image holds the backend, the built frontend and libvips. It needs PostgreSQL 17 or 18, a private S3
bucket and an https address in front of it. See [ADR 0012](adr/0012-deployment.md).

## Try the production image locally

```sh
docker compose --profile app up --build --wait     # http://localhost:8080, owner / vault-dev
cd e2e && npm ci && npx playwright install chromium && npm test
```

It runs with production settings, a local database and a stand-in for S3. Use Chrome or Firefox:
Safari does not keep secure cookies on `http://localhost`.

## First deployment on Railway

This repository is public. Real values belong only in the settings of the host.

Railway provides the database, the private bucket and the https address, so no other account is needed. Use at
least the Hobby plan: free services sleep and get too little memory.

1. Create an empty project, and let Railway's GitHub app read this repository.
2. Paste the [prompt](railway-agent-prompt.md) into the Railway Agent, then review and deploy the staged
   changes.

### After the agent has finished

1. Check in the settings of the bucket that **Browser access (CORS)** names the address of the application.
   Without it, uploads fail.
2. **Password.** Choose a long, unique one and create its hash. The command asks for the password:

   ```sh
   htpasswd -nBC 12 owner | cut -d: -f2
   ```

   Put the result, which starts with `$2y$`, into `CYMBAL_OWNER_PASSWORD_HASH` of the service `app`. Until
   then nobody can sign in, not even you.
3. **OpenAI key.** Put it into `CYMBAL_AI_API_KEY`. Seal both variables, so that nobody can read them again.
4. Deploy the change, sign in as `owner`, and upload a photo, a recording and a PDF. Railway's bucket has
   not been tried yet, only a stand-in that behaves like it.
5. Turn on backups, see below, before entering the collection.
6. **Before printing labels**, decide on the address. Labels contain it for good. For a domain of your own,
   add it to the service, set `CYMBAL_PUBLIC_URL` to it and add it to the bucket's CORS rule.

### Without the agent

[`.railway/railway.ts`](../.railway/railway.ts) describes the same project for the command line:

```sh
cd .railway && npm ci && cd ..
railway login
railway init                 # a new project, for the vault alone
railway config plan          # read it: it must only create things
railway config apply
```

> `apply` makes the project match the file, and **deletes** what the file does not name, databases
> included. Never run it in a project that holds anything else. `railway status` shows which one is linked.

Then generate a domain for `app` with port 8080, deploy again, allow it in the bucket's CORS settings, and go on
as above.

### AWS instead of Railway's bucket

Follow [Media storage](media-storage.md), leave out `CYMBAL_MEDIA_ENDPOINT` and enter the bucket, region and
keys yourself. AWS adds what Railway's buckets lack: old versions of files, and a key that can't delete
originals.

### Variables

| Variable | Value |
|---|---|
| `CYMBAL_DB_URL`, `_USERNAME`, `_PASSWORD` | From the database |
| `CYMBAL_PUBLIC_URL` | The https address, without a slash at the end |
| `CYMBAL_OWNER_PASSWORD_HASH` | From above. Empty or `change-me`: the owner can only sign in with Google |
| `CYMBAL_OWNER_USERNAME` | `owner` unless set. The owner signs in with it, or with his email |
| `CYMBAL_OWNER_EMAIL` | Optional: the owner's email. He can sign in with it and his password, or with Google at it. Nobody else can have an account with it |
| `CYMBAL_GOOGLE_CLIENT_ID` | Optional: the public client ID of the Google application, see [Accounts](#accounts). Without it, nothing about Google shows |
| `CYMBAL_ACCOUNT_MAIL_FROM` | Optional: the sender of the emails about accounts, such as `Fuzz Tienda <cuentas@fuzztienda.com>`, sent through Resend with `CYMBAL_MAIL_API_KEY`. Without it, none go out, see [Emails](#emails) |
| `CYMBAL_ORDER_MAIL_FROM` | Optional: the sender of the emails about orders, such as `Fuzz Tienda <pedidos@fuzztienda.com>`. Without it, the sender of the accounts |
| `CYMBAL_MAIL_REPLY_TO` | Optional: a mailbox that somebody reads, where answers to every email go. Without it, answers go to the sender, and the emails don't offer to answer |
| `CYMBAL_ORDER_NOTICE_TO` | Optional: where the shop hears about new orders. Without it, `CYMBAL_OWNER_EMAIL` |
| `CYMBAL_STRIPE_SECRET_KEY`, `CYMBAL_STRIPE_WEBHOOK_SECRET` | Optional and **secret**: paying online, see [Paying online](#paying-online). Off without both |
| `CYMBAL_CHECKOUT_COUNTRIES` | Optional: where the shop sends to, such as `MX,US`. The payment page asks for an address there. Without any, it asks for none |
| `CYMBAL_CHECKOUT_TAX`, `CYMBAL_CHECKOUT_TAX_CODE` | Optional: `true` lets Stripe Tax work out the IVA within the prices, see [Paying online](#paying-online) |
| `CYMBAL_CHECKOUT_LIVE` | `true` lets customers pay with live keys. Without it, live keys do nothing |
| `CYMBAL_MEDIA_BUCKET`, `CYMBAL_MEDIA_REGION` | From the bucket |
| `CYMBAL_MEDIA_ENDPOINT`, `CYMBAL_MEDIA_PATH_STYLE` | Only for services other than AWS. Path style is `false` unless set |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | From the bucket, whoever provides it |
| `CYMBAL_CLIENT_ADDRESS_HEADER` | The header in which the host passes on the client's address, `X-Real-IP` on Railway. Leave it out where no proxy sets it |
| `CYMBAL_AI_API_KEY` | Optional, turns on "Scan cymbals" and, with OpenAI, speaking a note |
| `CYMBAL_MAIL_API_KEY`, `_WEBHOOK_SECRET`, `_ADDRESS`, `_APPROVED_SENDERS` | Optional: purchases by email, see below |
| `CYMBAL_CONTACT_WHATSAPP`, `CYMBAL_CONTACT_MESSENGER` | Optional and **public**: how visitors reach the shop. An international number such as `+52` and ten digits, and the name of the Facebook page or its m.me link. Without one, its button is hidden |
| `CYMBAL_PRIVACY_NAME`, `CYMBAL_PRIVACY_ADDRESS`, `CYMBAL_PRIVACY_EMAIL` | **Public**: who answers for the data of clients, in the privacy notice at `/privacidad`. A full name or company, a postal address, and an email that somebody reads. Visitors see the notice and its links once all three are set; admins see it as a draft before |
| `CYMBAL_CUTOUT_URL`, `CYMBAL_CUTOUT_TOKEN` | Optional: the cut-out service, see below |
| `CYMBAL_AI_PROVIDER`, `CYMBAL_AI_MODEL` | Optional: `openai` (the default) or `claude`, and a model other than the usual one |
| `CYMBAL_AI_IMAGE_MODEL` | Optional: another model of OpenAI that paints empty rooms for photoshoots. It uses `CYMBAL_AI_API_KEY`, and only after a click |
| `CYMBAL_EBAY_CLIENT_ID`, `CYMBAL_EBAY_CLIENT_SECRET`, `CYMBAL_EBAY_ENVIRONMENT` | Optional: Gear Scout searches eBay, see below. `sandbox` unless set |
| `CYMBAL_EBAY_DAILY_CALLS`, `CYMBAL_EBAY_PAGES_PER_RUN` | Optional: at most 4,000 calls a day and 2 pages of 100 listings per run unless set |
| `CYMBAL_SOUND_MOST_SECONDS`, `_MOST_MEGABYTES`, `_LEAD_SECONDS`, `_TAIL_SECONDS`, `_CEILING_DB`, `_MOST_GAIN_DB` | Optional: how recordings are prepared. `.env.example` has the usual values |

Never set `SPRING_PROFILES_ACTIVE=dev` on a reachable host. That profile has a public password.

## Accounts

Anybody can create a client account at `/registro`, with an email and a password, or with Google once it is set up.
Clients see the shop and their own account at `/cuenta`, nothing of the private area. Admins see everything you see,
except the page **Admins** behind the three dots, where you make people admins by the email they registered with or
their Google email, and take it away again. Taking it away signs them out at once. See
[ADR 0058](adr/0058-client-and-admin-accounts.md).

- **Your own sign-in** stays as it was: your username and password. Set `CYMBAL_OWNER_EMAIL` to sign in with your
  email too, and with Google at it.
- **An admin needs a confirmed email.** A Google account counts. A password account confirms its email with a link,
  which only goes out once `CYMBAL_ACCOUNT_MAIL_FROM` is set and Resend may send from that domain. Until then, make
  people admins by their Google email.
- **A forgotten password** is set again at `/cuenta/olvide-mi-contrasena`, linked from the sign-in page, with a link
  by email that works for an hour and once. Google accounts can set a password the same way. Your own password stays
  in the settings.
- **Google:** in the Google Cloud console, create an OAuth client of the type *Web application*, add the address of
  the site to its *Authorized JavaScript origins*, and put its client ID into `CYMBAL_GOOGLE_CLIENT_ID`. The ID is
  public, there is no secret to keep. The consent screen needs the name of the shop and a privacy notice.

## Emails

The shop sends emails about accounts (welcome, confirming the email, a forgotten password, a changed password, a new
admin, a deleted account) and about orders (received, paid, shipped, not paid after all, and a notice to the shop).
All go through Resend, in Spanish or English as the account chose. See [ADR 0060](adr/0060-emails-of-the-shop.md).

**Until it is set up, nothing goes out**: each email is only noted in the log, and in full with its links in the
`dev` profile. The page **Emails** behind the three dots shows every email with made-up contents and says whether
they go out. To set it up:

1. In Resend, add the domain for sending, such as `fuzztienda.com`, and put the DNS records it shows at the
   registrar: SPF and DKIM, and the MX record for bounces. Add a DMARC record too, such as
   `v=DMARC1; p=none; rua=mailto:<a mailbox you read>`. Wait until Resend shows the domain as verified.
2. Create an API key that may send, and put it into `CYMBAL_MAIL_API_KEY`. The same key receives the emails about
   purchases, so give it full access if both are used.
3. Set `CYMBAL_ACCOUNT_MAIL_FROM`, and if you like `CYMBAL_ORDER_MAIL_FROM`, `CYMBAL_MAIL_REPLY_TO` and
   `CYMBAL_ORDER_NOTICE_TO`. The reply address must be a real mailbox: Resend only sends.
4. Set `CYMBAL_PUBLIC_URL` to the address people use, such as `https://fuzztienda.com`, because every link in the
   emails and their logo start with it.
5. Check: the page **Emails** says that emails go out, a new password account gets the welcome, and **Forgot your
   password?** on the sign-in page sends a link that works.

## Paying online

Customers pay on Stripe's own page, so no card number ever reaches this application. It is off until both secrets
are set. See [ADR 0063](adr/0063-stripe-hosted-checkout.md).

**Try it on your computer first.** With test keys only admins can check out and no money moves, but the cymbals of a
test order are really marked as sold and leave the shop. So never try it with the real collection.

1. In Stripe, switch to a sandbox or test mode and create a restricted key, `rk_test_…`, that may
   write Checkout Sessions and read PaymentIntents, Refunds and Disputes. A full key, `sk_test_…`, works too, but can do
   much more if it is ever stolen.
2. Install the [Stripe CLI](https://docs.stripe.com/stripe-cli), sign in with `stripe login`, and run
   `stripe listen --forward-to localhost:8080/api/payments/stripe/webhook`. It prints a signing secret, `whsec_…`.
3. Start the application with both as `CYMBAL_STRIPE_SECRET_KEY` and `CYMBAL_STRIPE_WEBHOOK_SECRET`, sign in as the
   owner, put a cymbal that is for sale into the cart, and pay with one of
   [Stripe's test cards](https://docs.stripe.com/testing). The page **Orders** shows the order as paid.

**Before the first real payment, decide:**

- **Shipping.** The application charges only the cymbals. The cart, the payment page and the emails say that shipping
  is not included and will be agreed on. If that is how you want to sell, set the countries that you send to in
  `CYMBAL_CHECKOUT_COUNTRIES`. Rates of any kind have to be built first.
- **Taxes.** None are calculated or shown unless `CYMBAL_CHECKOUT_TAX` is `true`. Then Stripe Tax works out the IVA
  that the prices include: the customer pays the price of the shop, and the order, its emails and the payment page say
  how much of it is IVA. Set it up in Stripe first, in the sandbox and again in live mode, because settings are not
  copied:
  1. Under **Tax**, enter the address of the shop and add the registration for Mexico. Without it, Stripe finds no tax
     and says nothing. The page of an order warns you then.
  2. Set `CYMBAL_CHECKOUT_COUNTRIES=MX`, because the tax depends on the address.
  3. Ask your accountant about the category, which is Stripe's *General - Tangible Goods* unless
     `CYMBAL_CHECKOUT_TAX_CODE` says otherwise, and about IVA on used cymbals. Stripe Tax doesn't know the lower rate of
     the border regions, charges a fee of its own, and files nothing with the SAT.

  Shipping that you charge apart is not part of it, and neither is the factura: customers are told to ask you for one.

**Go live:**

1. In Stripe's live mode, add a webhook endpoint for `https://<your address>/api/payments/stripe/webhook` with the
   events `checkout.session.completed`, `checkout.session.async_payment_succeeded`,
   `checkout.session.async_payment_failed`, `checkout.session.expired`, `charge.refunded`, `refund.updated`,
   `refund.failed`, `charge.dispute.created`, `charge.dispute.updated` and `charge.dispute.closed`. It has its own
   signing secret.
2. Choose in Stripe which ways to pay customers get. Payments in cash can take days; the cymbal stays reserved.
3. Create a restricted live key, `rk_live_…`, with the same permissions as for the trial. Set it and that secret on the
   host and seal both. Then set `CYMBAL_CHECKOUT_LIVE=true`.
4. Set up the [emails](#emails), or look at the page **Orders** yourself: without them nobody hears of an order.
5. Buy something cheap yourself, and refund it in Stripe.

**Afterwards:**

- Refunds are made in Stripe. The order shows what Stripe confirms as refunded, and the customer gets an email once all
  of it is, unless the order was already sent. The cymbals stay marked as sold: if you keep them, offer them again yourself.
- If a customer's bank disputes a payment, the order says so. Answer in Stripe, before its deadline.
- An order marked *Needs a look* was paid, but something is wrong: the page of the order says what.
- To stop selling, set `CYMBAL_CHECKOUT_LIVE=false` and leave the keys in place, so that open payments still end
  properly. Without the keys, their cymbals would stay reserved.

## Gear Scout

Gear Scout keeps searching marketplaces for equipment you might buy. Without keys it works, but finds nothing, and its
**Sources** page says which variables are missing. It never signs in with your eBay account and never buys anything.

**eBay** is searched with its Browse API, signed in as an application of yours:

1. Create a free account at [developer.ebay.com](https://developer.ebay.com) and create an application. It gets a
   sandbox and a production key set. The **App ID** is the client id and the **Cert ID** the client secret.
2. Start with the sandbox: set `CYMBAL_EBAY_ENVIRONMENT=sandbox`, `CYMBAL_EBAY_CLIENT_ID` and
   `CYMBAL_EBAY_CLIENT_SECRET` on Railway and seal the secret. The sandbox has only test listings.
3. The Browse API in production is meant for eBay partners. eBay asks for an application through its Partner Network,
   reviews it and may say no. Only after eBay approves it, put the production keys in and set
   `CYMBAL_EBAY_ENVIRONMENT=production`.
4. Press **Test connection** on the Sources page.

What leaves the vault: the words of your searches, the countries and postal code you chose, and the application keys,
to eBay only. What eBay returns stays in the database: never with a history of prices, never sent to an AI and never
used for valuations or suggested prices. Listings are hidden when they are more than six hours old, until they are
checked again, and their content is removed seven days after they were last seen; your own decisions stay. The licence
is summarised in [ADR 0056](adr/0056-ebay-for-gear-scout.md).

To change keys, change the variables and redeploy. To switch eBay off, remove them.

## The cut-out service

Optional. It separates cymbals from their surroundings for studio pictures. Without it, that part of the app
stays hidden. See [ADR 0017](adr/0017-cut-out-service.md).

On Railway, add a second service to the same project, from the same repository and branch:

| Setting | Value |
|---|---|
| Root directory | `cutout` |
| Watch path | `/cutout/**`, so that other changes don't build it again |
| Health check | `/health` |
| Public domain | **None** |
| Memory limit | 8 GB. With 4 GB and a thread for every core of the host, it ran out of memory |
| `CUTOUT_THREADS` | `8`, or the number of cores the service may use |
| `MALLOC_ARENA_MAX` | `2` |
| `PORT` | `8000` |
| `CUTOUT_TOKEN` | A random secret of at least 20 characters, for example from `openssl rand -hex 32` |

Then set in the service of the vault:

| Variable | Value |
|---|---|
| `CYMBAL_CUTOUT_URL` | `http://${{cutout.RAILWAY_PRIVATE_DOMAIN}}:8000` |
| `CYMBAL_CUTOUT_TOKEN` | `${{cutout.CUTOUT_TOKEN}}` |

The main photo of every new cymbal is cut out by itself, so the service works after each registration.

It uses 3 to 4 GB while it works on a photo and a few megabytes otherwise. "cut.py ended with -9" in its log
means that the memory ran out.

To try it on a computer with enough free memory:

```sh
docker build -t cut-out cutout
docker run --rm -p 8000:8000 -e CUTOUT_TOKEN=any-secret-of-20-characters cut-out
python cutout/tests/check_service.py http://127.0.0.1:8000 any-secret-of-20-characters
```

## Purchases by email

Optional. The owner forwards the email of a purchase, and it becomes a draft to review. See
[ADR 0020](adr/0020-purchases-by-email.md). Not yet tried with a real account ([issue 35](https://github.com/DanielFuzzy/fuzz-tienda/issues/35)).

1. Create a free account at [resend.com](https://resend.com). A domain of your own is not needed.
2. Under **Emails → Receiving**, open the menu with the three dots and choose **Receiving address**. It ends in
   `.resend.app`. Anything may stand before the `@`; choose something that is hard to guess.
3. Under **API Keys**, create a key with **Full access**. A key that can only send is refused.
4. Under **Webhooks**, add `https://<your address>/api/mail/received` for the event `email.received`, and copy its
   signing secret, which starts with `whsec_`.
5. Set these in the service of the vault, seal the first two, and deploy:

| Variable | Value |
|---|---|
| `CYMBAL_MAIL_API_KEY` | The key |
| `CYMBAL_MAIL_WEBHOOK_SECRET` | The signing secret |
| `CYMBAL_MAIL_ADDRESS` | The address from step 2, as you want to see it in the app |
| `CYMBAL_MAIL_APPROVED_SENDERS` | Your own address. Several are separated by commas |

The page "Register a cymbal" then shows the address. Drafts appear there a little after forwarding.

**With a filter that forwards by itself**, the shop stays the sender, so add its domain, for example
`you@example.com,@ebay.com`. Look at the sender in a real email first: `@ebay.com` does not include
`@reply.ebay.com` or `@ebay.es`. Mail providers send a code to a new forwarding address first. The vault ignores
that email; read it in Resend under Emails → Receiving.

## Updates

Railway builds `main` after every push and switches over once `/actuator/health/readiness` answers.
Changes to the database run at startup.

To go back, redeploy the previous version in Railway. The database does not go back with it: if the
newer version had changed the tables, the older one may not start. Take a backup before an update that
contains a new file in `db/migration`.

## Backups

Use both kinds. They protect against different accidents.

**Snapshots by Railway** of the database's volume. Turn on the daily, weekly and monthly schedules in
its Backups tab; not every plan starts with them. They can only be restored inside the same project,
and disappear with the volume.

**Files of your own**, kept somewhere else. They need Docker and the public address of the database
(`DATABASE_PUBLIC_URL`, which exists only while public access is on; turn it off again afterwards).

```sh
export DATABASE_URL='postgresql://…'
infra/database/backup.sh                          # writes backups/cymbal-vault-<time>.dump
infra/database/restore-test.sh backups/<file>     # restores into a throwaway database, counts rows
```

The file holds prices, sellers and notes, unencrypted. Git ignores it; store it privately. Run the
restore test on a new file now and then. A backup that was never restored is only a hope.

To restore for real, create an empty database, then:

```sh
DATABASE_URL='postgresql://…new…' infra/database/restore.sh backups/<file>
```

It refuses a database that already holds a collection. Point the application at the new one.

For a database of version 18, put `POSTGRES_IMAGE=postgres:18-alpine` in front of these commands.

Photos and recordings are not part of this. The application never deletes originals, but **Railway neither
backs up its buckets nor keeps old versions**, and a deleted bucket can be recovered for 52 hours only. Keep
the pictures you can't replace somewhere else too. On AWS, versioning covers this, see
[Media storage](media-storage.md).

## When something goes wrong

| What you see | What it means |
|---|---|
| The application stops at startup | The last lines of the log name the missing or invalid variable |
| `/actuator/health/readiness` is not `UP` | The database can't be reached |
| "Too many attempts to sign in" | 10 failures from one address or 100 altogether within 15 minutes. Wait, or restart the application. Open sessions go on working |
| Nobody can sign in, and the log says "The vault is locked" | Neither `CYMBAL_OWNER_PASSWORD_HASH` nor `CYMBAL_OWNER_EMAIL` is set |
| Uploads fail at once | The address in the bucket's CORS rules is not the one in the browser |
| Pictures stay on "Preparing" | See [Media storage](media-storage.md#when-something-goes-wrong) |
| A forwarded email does not appear | The page "Register a cymbal" lists ignored emails and why. If it is not there either, look at the webhook in Resend: 401 means a wrong signing secret, 404 that a variable is missing |
| An amount has no conversion | The rate service was unreachable. The page offers to try again |

**A password got out.** Set a new `CYMBAL_OWNER_PASSWORD_HASH`. The restart ends every session.
**An AWS, AI or mail key got out.** Revoke it at the provider first, then set a new one.

## Regular care

- Merge Dependabot's monthly updates when CI is green. That also renews the system packages in the image.
- Turn on Dependabot alerts and security updates in the repository settings.
- Once a year, or before a major update: a fresh backup and a restore test.
