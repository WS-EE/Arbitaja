---
paths:
  - "app/docker-compose.yaml"
  - "app/docker-build/**"
  - "app/.env-example"
  - "app/README.md"
  - "app/backend/dev.env"
  - "docs/operations/**"
  - ".github/dependabot.yml"
---

# Deployment & environment

All services are defined in `app/docker-compose.yaml` and selected with profiles. Run commands from `app/`. The operator guides are `docs/operations/configuration.md` (every env variable), `deployment.md` (profiles, routing, SSL proxy, firewall) and `maintenance.md` (backups, upgrades, logs, key rotation). `app/README.md` is a short quick start that links to them. Update those pages with any change here; this rule keeps only what matters when changing the Docker setup.

## Environment variables

The variables are listed in `docs/operations/configuration.md`. Pitfalls when changing the setup:

- `POSTGRES_URL` is `host:port` only (e.g. `db:5432`).
- `VITE_APP_API_ENDPOINT` must be exactly `api/` (matching the nginx `location /api/`); with the old `api/v1/` every call 401s and the app hangs on "Loading backend".
- The postgres container creates its superuser from `POSTGRES_USER` (unset, so `postgres`); the backend logs in as `POSTGRES_USERNAME`. They must match.
- Liquibase seed changesets run once, so changing `ADMIN_*` in `.env` later does nothing.
- `app/.env` and `app/database_data/` are gitignored. `app/backend/dev.env` holds values for running the backend **outside Docker** (Postgres on `localhost:5432`, base URL `http://localhost:8080/`, empty API endpoint).

## Profiles

### dev profile

`--profile dev`, served on host port 3000 (port 80 would need admin rights on Linux):

- `backend-dev`: `eclipse-temurin:25.0.5.1_2-jdk` running the Maven wrapper (`./mvnw spring-boot:run`; Maven's version is in `.mvn/wrapper/maven-wrapper.properties`). Its `environment:` sets `SESSION_COOKIE_SECURE=false` (dev is plain http) and `API_DOCS_ENABLED=true` (for Swagger and `npm run generate:api`); both are off/secure by default because `app/.env` is shared with prod. Dependencies are downloaded at image build time (`mvn dependency:copy-dependencies`) and the container runs `mvn spring-boot:run`. `backend/src` and `backend/target` are mounted, so code changes need only a container restart or devtools reload. Maven never deletes files from the mounted `target/` whose source is gone. An old `target/classes/application.properties` there overrides `application.yaml`, and the datasource then fails with `Driver ... claims to not accept jdbcUrl, db:5432`. Clear `backend/target` (it is root-owned, so delete it from a container or with sudo) when the backend fails at startup after a big change. A `pom.xml` change needs `docker compose --profile dev build backend-dev`.
- `frontend-dev`: `node:26.15.0-alpine` running `npm run dev` on :3000. `frontend/src` and `frontend/public` are mounted for HMR. A `package.json` change needs a rebuild. `vite.config.ts` allows the host `frontend-dev` so the proxy can reach it, plus the host name of `VITE_APP_BASE_URL` (Vite answers 403 "Blocked request" to any other `Host`). `vite.config.ts` and `.env` are copied into the image, so changing either needs `docker compose --profile dev build frontend-dev`.
- `proxy`: image `arbitaja/dev/proxy`, built from `nginx:1.30.9-alpine` (`docker-build/dev/nginx.conf`, copied into the image by `dev-proxy.dockerfile`, so changes need `docker compose --profile dev build proxy`), listening on :80 in the container and published as host port 3000. Only the proxy is published; `frontend-dev` isn't, as its :3000 would clash:
  - `/` → `frontend-dev:3000`, with WebSocket upgrade headers so Vite's HMR socket works through the proxy
  - `/api/` → `backend-dev:8080/` by default (see Routing invariant)
  - `/swagger` → backend Swagger UI
  - `API_DOCS_ENDPOINT` (default `/api-docs`) → backend OpenAPI JSON
  - nginx resolves `backend-dev` once, at start. Under Podman a restarted `dev_backend` can get a new IP, and the proxy then answers 502 (`Host is unreachable` in its log) until `docker exec dev_proxy nginx -s reload`.
- `db`: shared with prod.

### prod profile

`--profile prod`, served on port 8080, meant to sit behind a separate SSL-terminating reverse proxy:

- `backend`: multi-stage build, `./mvnw clean package -DskipTests` on `eclipse-temurin:25.0.5.1_2-jdk`, then `eclipse-temurin:25.0.5.1_2-jre-alpine` running `java -jar backend.jar` as the unprivileged user `arbitaja` (uid 10001, like the agent's image); the backend writes only to `/tmp` and, with the built-in agent, to the `agent-keys` and `agent-config` volumes (the image creates `/run/arbitaja-agent/keys`, `config` and `state` owned by `arbitaja`, mode `0700`, as the agent's image does, so new volumes take that owner and mode; Podman applies them again whenever an empty volume is mounted), so keep anything new it writes there or on a volume the user owns. A compose `healthcheck` calls `/health` with busybox `wget`, and `frontend` waits for it (`service_healthy`). It must stay `package`: since failsafe 3.6, `-DskipTests` no longer skips the integration tests, and `install`/`verify` would run the E2E tests without a database.
- `frontend`: multi-stage build, `npm ci` (exactly `package-lock.json`) and `npm run build` with only `VITE_APP_BASE_URL` and `VITE_APP_API_ENDPOINT`, passed as `build.args` from `app/.env` (compose reads it for interpolation, and refuses to build without them). Never `COPY .env` into the build: it holds the database and admin passwords, which would stay in the build stage's layers (spec 0037). Then `nginx:1.30.9-alpine` (the stable line; `decisions/0021.*`). `docker-build/prod/nginx.conf` serves the SPA with a `try_files … /index.html` fallback and proxies `/api/` → `backend:8080/` by default. It answers `/api/swagger`, `/api/swagger-ui/…` and `/api/api-docs` with 404 (the backend also has them off without `API_DOCS_ENABLED=true`), passes `Host`, `X-Real-IP`, `X-Forwarded-For` and the outer proxy's `X-Forwarded-Proto` (falling back to its own scheme through a `map`), and adds the security headers to every response. The CSP is enforced (`Content-Security-Policy`), checked on every page in Chromium; a frontend change that loads external resources must widen it. The `map` is at the top of the file, which nginx includes in its `http` block.
- `db`: shared. It has a `pg_isready` healthcheck, and both backends wait for it (`depends_on … condition: service_healthy`), so nothing relies on `restart: always` at start (spec 0037).

### agent profile (Server Built-in Agent)

`--profile agent`, with `dev` or `prod`, and `BUILTIN_AGENT_ENABLED=true` (spec 0042, `decisions/0037.*` and `decisions/0044.*`). See [Server Built-in Agent](../../docs/operations/scoring-agent.md#server-built-in-agent).

- `agent`: built from `app/agent/Dockerfile` (`VERSION=builtin`), `-keys-dir` mode. It joins **only** the network `agent`, which `frontend` and `proxy` also join (they keep `default`), and reaches Arbitaja through nginx (`BUILTIN_AGENT_SERVER_URL`, `http://proxy/api/` for `backend-dev`); never give it the `default` network, which reaches the database and the backend.
- It runs as root only to read the backend's files and switch to `scripts` (uid 10002) for local checks: `cap_drop: ALL`, `cap_add` exactly `CHOWN`, `DAC_OVERRIDE`, `KILL`, `SETUID`, `SETGID`, `no-new-privileges`, `read_only`, `tmpfs /tmp`, `mem_limit`, `pids_limit`. Keep all of them; a new capability needs a decision.
- Keep `init: true` on the agent service. See [process handling](../../docs/operations/scoring-agent.md#how-it-runs) and `decisions/0046.*`.
- Volumes `agent-keys`, `agent-config` (backend rw, agent ro) and `agent-state` (agent rw, backend ro), mounted at the same paths under `BUILTIN_AGENT_DIR` in both containers. They are top-level named volumes, so they exist with any profile. No `depends_on`: the agent retries.

### db service

Both profiles: image `arbitaja/postgres:19`, built from `postgres:19.0` (the Debian image, not Alpine, so the collation stays glibc; `docker-build/postgres.dockerfile`, which only does `EXPOSE 5432`). `app/database_data/` is bind-mounted at `/var/lib/postgresql`, **not** `/var/lib/postgresql/data`: PostgreSQL 18+ images keep their data in `/var/lib/postgresql/<major>/docker`, so it is in `app/database_data/19/docker`, and a mount at the old path would be ignored. A new major version needs a dump and restore (`docs/operations/maintenance.md`). The port is **not published to the host**; add `ports: ["5432:5432"]` locally if you want to run the backend or E2E tests from the host. Liquibase creates the schema when the backend starts.

Every bind mount carries an SELinux relabel flag (`:z`, and `:Z` on `database_data`). Without it, rootless Podman on an SELinux host (RHEL, Fedora) gets `Permission denied` on the mounts: Postgres loops on `chown`, and the backend can't write `target/` and never reaches Liquibase. Docker on hosts without SELinux ignores the flags. Keep the flags on any new mount.

### Containers and versions

Container names: `dev_frontend`, `dev_backend`, `dev_proxy`, `frontend`, `backend`, `agent` (profile `agent`), `postgresql`. Useful commands: `docker logs -f dev_backend`, `docker exec -it postgresql psql -U postgres -d arbitaja`.

Pin each base image to an exact version. Use the full image name (`docker.io/library/…`) where Podman has no short-name alias. Keep the JDK image and Maven wrapper for both backend builds. Follow [the version policy and Docker filter checks](../../docs/contributing.md#updating-dependencies) when you change an image or `.github/dependabot.yml` (`decisions/0021.*`, `decisions/0034.*`). See [security updates](../../docs/security.md#keeping-dependencies-up-to-date) for the repository settings.

Because the `VITE_*` values are baked in at build time, the prod frontend image must be rebuilt whenever they change.

## Routing invariant

Compose supplies the same `SERVER_PORT`, `SERVER_BASE_PATH` and `API_DOCS_ENDPOINT` to nginx and Spring. The nginx image sources `docker-build/19-backend.envsh` before it expands the templates. Keep the health check and the public cookie path in step with these routes (see `docs/operations/deployment.md`). Both nginx configs replace the public `/api` prefix with the internal context path, so controller paths stay prefix-free (`/v2/...`, `/login-user`, `/health`). A new backend path is reachable at `/api/<path>` without changing nginx. Check the public paths (`app.public-apis`) and CORS. Keep the 5 MiB limit on the exact agent outcomes path in both profiles. The nested location needs its own `proxy_pass`.
