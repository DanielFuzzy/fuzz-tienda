# CYMBAL VAULT

A digital vault for a physical cymbal collection. Every cymbal has its own permanent record, even
when two of them are the same model. The repository is called `fuzz-tienda` for historical reasons.

## What works today

- Sign-in for a single owner; the whole API needs it.
- Catalog of manufacturers and cymbal models.
- Registering, editing, archiving and restoring individual cymbals.
- Dated, append-only condition assessments with recorded damage.
- Search and filters, a cymbal profile, and a dashboard with collection counts.

QR codes, storage, media, acquisitions, AI ingestion and valuation are **not built yet**. See the
[roadmap](docs/roadmap.md).

## Run it locally

You need JDK 25 or newer, Node 24 and Docker.

```sh
docker compose up -d --wait                                            # PostgreSQL on port 5432

cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev    # http://localhost:8080
cd frontend && npm ci && npm start                                     # http://localhost:4200
```

Open http://localhost:4200 and sign in as `owner` with `vault-dev`. Those credentials exist only in
the `dev` profile.

- Health: http://localhost:8080/actuator/health (also `/liveness` and `/readiness`)
- API documentation, once signed in: http://localhost:8080/swagger-ui/index.html

## Check it

| | Backend (`backend/`) | Frontend (`frontend/`) |
|---|---|---|
| Tests | `./mvnw verify` | `npm test -- --watch=false` |
| Fast tests, no Docker | `./mvnw test` | |
| Lint and format | `./mvnw spotless:check` | `npm run lint && npm run format:check` |
| Build | `./mvnw package` | `npm run build` |

`./mvnw spotless:apply` and `npm run format` fix formatting. The integration tests start their own
PostgreSQL with Testcontainers. With Colima, tell it where Docker is:

```sh
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

## Configuration

Outside the `dev` profile everything comes from environment variables, listed in
[.env.example](.env.example). The backend stops at startup if a required one is missing.

## Documentation

- [Architecture](docs/architecture.md)
- [Roadmap and open decisions](docs/roadmap.md)
- [Decision records](docs/adr)
