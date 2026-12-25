# Deployment and operation

**Nothing has been deployed yet.** The production image and the backups are tested on a developer's
computer and in CI. The steps for Railway and AWS follow their documentation, but have not been run.

One image holds the backend, the built frontend and libvips. It needs PostgreSQL 17, a private S3
bucket and an https address in front of it. See [ADR 0012](adr/0012-deployment.md).

## Try the production image locally

```sh
docker compose --profile app up --build --wait     # http://localhost:8080, owner / vault-dev
cd e2e && npm ci && npx playwright install chromium && npm test
```

It runs with production settings, a local database and a stand-in for S3. Use Chrome or Firefox:
Safari does not keep secure cookies on `http://localhost`.

## First deployment

This repository is public. Real values belong only in the settings of the host.

1. **Address.** Choose it first ([issue 10](https://github.com/DanielFuzzy/fuzz-tienda/issues/10)).
   Printed labels contain it for good.
2. **Bucket.** Follow [Media storage](media-storage.md), with that address in the CORS rules.
3. **Owner account.** Choose a long, unique password and create its hash with
   `htpasswd -nBC 12 owner` (the part after `owner:`).
4. **Railway.** [`.railway/railway.ts`](../.railway/railway.ts) describes the database and the
   application.

   ```sh
   cd .railway && npm ci && cd ..
   railway login
   railway init                 # a new project, for the vault alone
   railway config plan          # read it: it must only create things
   railway config apply
   ```

   > `apply` makes the project match the file, and **deletes** what the file does not name, databases
   > included. Never run it while linked to a project that holds anything else. `railway status` shows
   > which one is linked.

5. **Variables.** Set those marked `preserve()` in the settings of the `app` service. Until then the
   application stops at startup and names what is missing.
6. **Domain.** Add the address as `domains: ['vault.example.com']` to the service in `railway.ts`, then
   plan and apply again. Railway shows the DNS record to create.
7. **Check.** Sign in, upload a photo, a recording and a PDF, then print one label and scan it with a
   phone.
8. **Backups.** Turn them on, see below, before entering the collection.

### Variables

| Variable | Value |
|---|---|
| `CYMBAL_DB_URL`, `_USERNAME`, `_PASSWORD` | Filled from the database by `railway.ts` |
| `CYMBAL_PUBLIC_URL` | The https address, without a slash at the end |
| `CYMBAL_OWNER_USERNAME`, `CYMBAL_OWNER_PASSWORD_HASH` | From step 3 |
| `CYMBAL_MEDIA_BUCKET`, `CYMBAL_MEDIA_REGION` | From step 2 |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | A user with only `infra/s3/iam-policy.json` |
| `CYMBAL_CLIENT_ADDRESS_HEADER` | The header in which the host passes on the client's address, `X-Real-IP` on Railway. Leave it out where no proxy sets it |
| `CYMBAL_AI_API_KEY` | Optional, turns on "Scan a cymbal" |
| `CYMBAL_AI_PROVIDER`, `CYMBAL_AI_MODEL` | Optional: `openai` (the default) or `claude`, and a model other than the usual one |

Never set `SPRING_PROFILES_ACTIVE=dev` on a reachable host. That profile has a public password.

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

Photos and recordings are not part of this. The bucket keeps originals, the application may not delete
them, and versioning protects against accidents outside it, see [Media storage](media-storage.md).

## When something goes wrong

| What you see | What it means |
|---|---|
| The application stops at startup | The last lines of the log name the missing or invalid variable |
| `/actuator/health/readiness` is not `UP` | The database can't be reached |
| "Too many attempts to sign in" | 10 failures from one address or 100 altogether within 15 minutes. Wait, or restart the application. Open sessions go on working |
| Uploads fail at once | The address in the bucket's CORS rules is not the one in the browser |
| Pictures stay on "Preparing" | See [Media storage](media-storage.md#when-something-goes-wrong) |
| An amount has no conversion | The rate service was unreachable. The page offers to try again |

**A password got out.** Set a new `CYMBAL_OWNER_PASSWORD_HASH`. The restart ends every session.
**An AWS or AI key got out.** Revoke it at the provider first, then set a new one.

## Regular care

- Merge Dependabot's monthly updates when CI is green. That also renews the system packages in the image.
- Turn on Dependabot alerts and security updates in the repository settings.
- Once a year, or before a major update: a fresh backup and a restore test.
