---
paths:
  - "app/docker-compose.yaml"
  - "app/docker-build/**"
  - "app/.env-example"
  - "app/README.md"
  - "app/backend/dev.env"
---

# Deployment & environment

All services are defined in `app/docker-compose.yaml` and selected with profiles. Run commands from `app/`. `app/README.md` has the operator install guide, including an example host nginx SSL reverse proxy and nftables rules.

## Environment variables (`app/.env`, template `app/.env-example`)

| Variable | Used by | Notes |
|---|---|---|
| `POSTGRES_DB`, `POSTGRES_USERNAME`, `POSTGRES_PASSWORD` | db, backend | DB name and credentials |
| `POSTGRES_URL` | backend | **`host:port` only** (e.g. `db:5432`); the backend builds `jdbc:postgresql://${POSTGRES_URL}/${POSTGRES_DB}` |
| `VITE_APP_BASE_URL` | frontend build, backend CORS, `generate:api` | public origin: `http://localhost/` in dev, `https://yourdomain.ee` in prod |
| `VITE_APP_API_ENDPOINT` | frontend, backend OpenAPI server URL | API prefix, must be exactly `api/` (matches the nginx `location /api/`). Old `.env` files have `api/v1/`; with that, every frontend call 401s and the app hangs on "Loading backend". Rebuild the frontend image after changing it. |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | Liquibase seed | default admin account (only applied when the seed changeset first runs) |
| `API_KEY` | backend `ApiKeyFilter` | `X-API-KEY` for recording scores from external tools |

Optional backend variables (defaults in `application.yaml`): `SERVER_PORT`, `SERVER_BASE_PATH`, `API_DOCS_ENDPOINT`, `COMPETITOR_USERNAME`, `COMPETITOR_PASSWORD`, and `APP_REMEMBER_ME_KEY` (the remember-me cookie signing key; set it in prod).

`app/.env` and `app/database_data/` are gitignored. `app/backend/dev.env` holds values for running the backend **outside Docker** (Postgres on `localhost:5432`, base URL `http://localhost:8080/`, empty API endpoint).

Changing admin credentials in `.env` after the first start does nothing, because Liquibase seed changesets run only once. Change the password in the app, or reset the DB.

## Profiles

**dev** (`--profile dev`), served on port 80:
- `backend-dev`: `maven:3.9.9-eclipse-temurin-23`. Dependencies are downloaded at image build time (`mvn dependency:copy-dependencies`) and the container runs `mvn spring-boot:run`. `backend/src` and `backend/target` are mounted, so code changes need only a container restart or devtools reload. Maven never deletes files from the mounted `target/` whose source is gone. An old `target/classes/application.properties` there overrides `application.yaml`, and the datasource then fails with `Driver ... claims to not accept jdbcUrl, db:5432`. Clear `backend/target` (it is root-owned, so delete it from a container or with sudo) when the backend fails at startup after a big change. A `pom.xml` change needs `docker compose --profile dev build backend-dev`.
- `frontend-dev`: `node:lts-alpine` running `npm run dev` on :3000. `frontend/src` and `frontend/public` are mounted for HMR. A `package.json` change needs a rebuild. `vite.config.ts` allows the host `frontend-dev` so the proxy can reach it.
- `proxy`: nginx (`docker-build/dev/nginx.conf`, copied into the image by `dev-proxy.dockerfile`, so changes need `docker compose --profile dev build proxy`) on :80:
  - `/` → `frontend-dev:3000`, with WebSocket upgrade headers so Vite's HMR socket works through the proxy
  - `/api/` → `backend-dev:8080/` (prefix stripped)
  - `/swagger` → backend Swagger UI
  - `/api-docs` → backend OpenAPI JSON
- `db`: shared with prod.

**prod** (`--profile prod`), served on port 8080, meant to sit behind a separate SSL-terminating reverse proxy:
- `backend`: multi-stage build, `mvn clean install -DskipTests` on `maven:3.9.9-eclipse-temurin-23`, then `eclipse-temurin:23-jre` running `java -jar backend.jar`.
- `frontend`: multi-stage build, `npm run build` (with `.env` baked in, then removed), then `nginx:stable-alpine`. `docker-build/prod/nginx.conf` serves the SPA with a `try_files … /index.html` fallback and proxies `/api/` → `backend:8080/`. Swagger and `/api-docs` are not exposed in prod.
- `db`: shared.

**db** (both profiles): `postgres:17` (`docker-build/postgres.dockerfile`, which only does `EXPOSE 5432`). Data is bind-mounted at `app/database_data/`. The port is **not published to the host**; add `ports: ["5432:5432"]` locally if you want to run the backend or E2E tests from the host. Liquibase creates the schema when the backend starts.

Container names: `dev_frontend`, `dev_backend`, `dev_proxy`, `frontend`, `backend`, `postgresql`. Useful commands: `docker logs -f dev_backend`, `docker exec -it postgresql psql -U postgres -d arbitaja`.

Java versions don't all match: the pom targets Java 21, while the Docker images build and run on Temurin 23. Code must compile on 21.

Because the `VITE_*` values are baked in at build time, the prod frontend image must be rebuilt whenever they change.

## Routing invariant

Both nginx configs strip `/api/`, so backend paths stay prefix-free (`/v2/...`, `/login-user`, `/health`). A new backend path is reachable at `/api/<path>` without changing nginx. Only the public-path list (`app.public-apis`) and CORS care about exact paths.
