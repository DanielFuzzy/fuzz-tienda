# Prompt for the Railway Agent

Paste everything in the box into the agent of a **new, empty** Railway project. It contains no secrets.
What to do afterwards is in [Deployment and operation](deployment.md#after-the-agent-has-finished).

```text
Deploy my application in this project. It must stay private to one person, so follow the values exactly.
Create only what is listed. If you can't do a step yourself, don't replace it with something else: finish
the others, then tell me exactly what to click for that one.

1. DATABASE
Add a PostgreSQL database named "Postgres" (version 17 or 18) with a persistent volume. Don't turn on
public access. Turn on daily and weekly backups of its volume if my plan allows it.

2. BUCKET
Create a Railway storage bucket named "media", in the region nearest to the application. Keep it private.

3. APPLICATION
Create a service named "app" from the GitHub repository DanielFuzzy/fuzz-tienda, branch main.
- Build with the Dockerfile in the root folder. No build command, start command or root directory.
- Exactly 1 replica, always on (no sleeping or serverless mode), at least 1 GB of memory allowed.
- Health check path: /actuator/health/readiness with a timeout of 300 seconds.
- Restart on failure, at most 10 times.
- No volume.
- Before the first deployment, generate a public Railway domain for it with target port 8080.

4. VARIABLES of the service "app"
Use these reference variables as they are, and adapt only the names "Postgres" and "media" if the resources
are called differently:

PORT=8080
CYMBAL_PUBLIC_URL=https://${{RAILWAY_PUBLIC_DOMAIN}}
CYMBAL_CLIENT_ADDRESS_HEADER=X-Real-IP
CYMBAL_DB_URL=jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}
CYMBAL_DB_USERNAME=${{Postgres.PGUSER}}
CYMBAL_DB_PASSWORD=${{Postgres.PGPASSWORD}}
CYMBAL_MEDIA_BUCKET=${{media.BUCKET}}
CYMBAL_MEDIA_REGION=${{media.REGION}}
CYMBAL_MEDIA_ENDPOINT=${{media.ENDPOINT}}
CYMBAL_MEDIA_PATH_STYLE=false
AWS_ACCESS_KEY_ID=${{media.ACCESS_KEY_ID}}
AWS_SECRET_ACCESS_KEY=${{media.SECRET_ACCESS_KEY}}
CYMBAL_OWNER_USERNAME=owner
CYMBAL_OWNER_PASSWORD_HASH=change-me
CYMBAL_AI_PROVIDER=openai
CYMBAL_AI_API_KEY=change-me

- PGHOST must be the private address, ending in .railway.internal.
- BUCKET is the real S3 name of the bucket, not its display name.
- Set CYMBAL_MEDIA_PATH_STYLE to true only if the bucket's Credentials tab says "path-style".
- Leave both "change-me" values alone. I replace them myself. Until then the application runs, but nobody
  can sign in. That is intended.
- Never set SPRING_PROFILES_ACTIVE.

5. BUCKET SETTINGS, once the domain exists
- Browser access (CORS): allow exactly the public https address of "app", without a slash at the end, with
  GET, HEAD and PUT and the header content-type. Don't choose "Any website".
- Lifecycle rule: delete files whose path starts with temporary/ after 2 days. No other rule.

6. DEPLOY AND CHECK
Deploy, then check that
- https://<domain>/actuator/health/readiness answers {"status":"UP"};
- the log of "app" says "The vault is locked: nobody can sign in until CYMBAL_OWNER_PASSWORD_HASH is set".
If the application stops at the start, the end of its log names the variable that is missing or wrong.

Finally give me: the public address, the names of the database and the bucket, anything I must click
myself, and any step you skipped. Don't print passwords or keys.
```
