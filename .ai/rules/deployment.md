---
paths:
  - "app/docker-compose.yaml"
  - "app/docker-build/**"
  - "app/.env-example"
  - "app/README.md"
  - "app/backend/dev.env"
  - ".github/dependabot.yml"
---

# Deployment & environment

Select services by profile in `app/docker-compose.yaml`. Run commands from `app/`. Update the quick start in `app/README.md` and the linked operator guides with each change.

- [`docs/operations/configuration.md`](../../docs/operations/configuration.md) lists all environment variables.
- [`deployment.md`](../../docs/operations/deployment.md) covers profiles, routing, SSL proxy and firewall.
- [`maintenance.md`](../../docs/operations/maintenance.md) covers backups, upgrades, logs and key rotation.

## Environment variables

- Use only `host:port` for `POSTGRES_URL` (for example `db:5432`).
- Set `VITE_APP_API_ENDPOINT` to `api/` to match nginx `location /api/`. With `api/v1/`, each request gets 401 and the app stays on “Loading backend”.
- The database uses `POSTGRES_USER` for the superuser (default `postgres`). The backend login `POSTGRES_USERNAME` must match.
- Liquibase runs each seed changeset once. Later changes to `ADMIN_*` in `.env` have no effect.
- Git ignores `app/.env` and `app/database_data/`. For a backend outside Docker, `app/backend/dev.env` uses PostgreSQL on `localhost:5432`, base URL `http://localhost:8080/` and an empty API endpoint.

## Profiles

### dev profile

Use `--profile dev` on host port 3000. Port 80 on Linux would require administrator rights. Development and production share `app/.env` and `db`.

#### Backend development

- `backend-dev` uses `eclipse-temurin:25.0.5.1_2-jdk`. The Maven wrapper runs the equivalent of `mvn dependency:copy-dependencies` at build time (`./mvnw -B -q dependency:copy-dependencies`). The container runs `./mvnw spring-boot:run` (the wrapper for `mvn spring-boot:run`).
- `environment:` sets `SESSION_COOKIE_SECURE=false` for HTTP and `API_DOCS_ENABLED=true` for Swagger and `npm run generate:api`. Keep secure cookies and disabled API documentation as defaults.
- Compose mounts `backend/src` and `backend/target`. After code changes, restart the container or reload with DevTools. After a `pom.xml` change, run `docker compose --profile dev build backend-dev`.
- Maven leaves files in the mounted `target/` after source removal. A previous `target/classes/application.properties` overrides `application.yaml`. The datasource then fails with `Driver ... claims to not accept jdbcUrl, db:5432`. For startup failures after large changes, clear `backend/target`. Root owns this directory. Use a container or sudo.

#### Frontend development

- `frontend-dev` runs `npm run dev` on port 3000 in `node:26.15.0-alpine`. Mount `frontend/src` and `frontend/public` for HMR.
- `vite.config.ts` permits `frontend-dev` for the proxy and the host from `VITE_APP_BASE_URL`. Vite rejects other `Host` values with 403 “Blocked request”.
- The image contains `vite.config.ts` and `.env`. After changes to either file or `package.json`, run `docker compose --profile dev build frontend-dev`.

#### Development proxy

`proxy` uses `arbitaja/dev/proxy` from `nginx:1.30.9-alpine`. Publish only proxy port 80 as host port 3000. Publishing `frontend-dev` on that port would cause a conflict. `dev-proxy.dockerfile` copies `docker-build/dev/nginx.conf` into the image. After changes, run `docker compose --profile dev build proxy`.

| Path | Destination |
| :--- | :--- |
| `/` | `frontend-dev:3000` with WebSocket upgrade headers for Vite HMR |
| `/api/` | `backend-dev:8080/` by default (see [routing](#routing-invariant)) |
| `/swagger` | Backend Swagger UI |
| `API_DOCS_ENDPOINT` (default `/api-docs`) | Backend OpenAPI JSON |

nginx resolves `backend-dev` only at startup. Podman can change the IP when `dev_backend` restarts. For HTTP 502 with `Host is unreachable` in the proxy log, run `docker exec dev_proxy nginx -s reload`.

### prod profile

Use `--profile prod` on port 8080 behind a separate SSL reverse proxy.

#### Production backend

- Build `backend` in stages. Run `./mvnw clean package -DskipTests` on `eclipse-temurin:25.0.5.1_2-jdk`. Keep `package`. Since Failsafe 3.6, `-DskipTests` does not skip integration tests. With `install` or `verify`, E2E tests would run without a database.
- On `eclipse-temurin:25.0.5.1_2-jre-alpine`, run `java -jar backend.jar` as unprivileged user `arbitaja` (UID 10001, as in the agent image).
- The backend writes only to `/tmp` and optional volumes `agent-keys` and `agent-config`. Keep new writes there or on a volume that the user owns.
- The backend and agent images give UID 10001 ownership of `/run/arbitaja-agent/keys`, `config` and `state` with mode `0700`. New volumes inherit these settings. Podman applies them at each mount of an empty volume.
- The Compose `healthcheck` calls `/health` with BusyBox `wget`. The `frontend` service waits for `service_healthy`.

#### Production frontend

- Run `npm ci` with `package-lock.json`, then `npm run build`. Compose reads `app/.env` for interpolation. Pass only `VITE_APP_BASE_URL` and `VITE_APP_API_ENDPOINT` as `build.args`. The build stops if a value is missing. Rebuild the image when `VITE_*` values change.
- Do not use `COPY .env` in the build. Its layers would retain the database and administrator passwords (spec 0037).
- Use stable `nginx:1.30.9-alpine` for the runtime stage (`decisions/0021.*`). `docker-build/prod/nginx.conf` serves the SPA with `try_files … /index.html` as fallback. It forwards `/api/` to `backend:8080/` by default.
- Return 404 for `/api/swagger`, `/api/swagger-ui/…` and `/api/api-docs`. The backend disables these paths unless `API_DOCS_ENABLED=true`.
- Forward `Host`, `X-Real-IP`, `X-Forwarded-For` and the outer proxy's `X-Forwarded-Proto`. Keep the `map` for fallback to the local scheme first in the file. nginx includes it in the `http` block.
- Add security headers to each response. nginx enforces `Content-Security-Policy`. Chromium checks covered each page. Extend the policy for new external resources.

### agent profile (Server Built-in Agent)

For the [Server Built-in Agent](../../docs/operations/scoring-agent.md#server-built-in-agent), use `--profile agent` with `dev` or `prod` and `BUILTIN_AGENT_ENABLED=true` (spec 0042, `decisions/0037.*` and `decisions/0044.*`).

- Build `agent` from `app/agent/Dockerfile` with `VERSION=builtin`. Run in `-keys-dir` mode.
- Connect the agent only to the `agent` network. `frontend` and `proxy` also use this network and keep `default`. Keep the agent off `default` because that network gives access to the database and backend.
- Route agent traffic through nginx (`BUILTIN_AGENT_SERVER_URL`, `http://proxy/api/` for `backend-dev`). The agent retries without `depends_on`.
- Use root only to read backend files and switch to `scripts` (UID 10002) for local checks. Keep `cap_drop: ALL`. Limit `cap_add` to exactly `CHOWN`, `DAC_OVERRIDE`, `KILL`, `SETUID` and `SETGID`. Each new capability must have a decision.
- Keep `no-new-privileges`, `read_only`, `tmpfs /tmp`, `mem_limit`, `pids_limit` and `init: true`. See [process handling](../../docs/operations/scoring-agent.md#how-it-runs) and `decisions/0046.*`.
- Mount top-level named volumes at identical paths under `BUILTIN_AGENT_DIR` in each container. They exist in all profiles. Only the backend can write `agent-keys` and `agent-config`. Only the agent can write `agent-state`. Each container can read all three volumes.

### db service

- Development and production use `arbitaja/postgres:19`. `docker-build/postgres.dockerfile` adds only `EXPOSE 5432` to Debian `postgres:19.0`. Keep Debian for glibc collation. Do not use Alpine.
- PostgreSQL 18 and later use `/var/lib/postgresql/<major>/docker`. Mount `app/database_data/` at `/var/lib/postgresql` for data in `app/database_data/19/docker`. A mount at `/var/lib/postgresql/data` has no effect. For a new major version, dump and restore as in [`docs/operations/maintenance.md`](../../docs/operations/maintenance.md#moving-from-postgresql-17-to-19).
- Keep the port internal. For local backend or E2E tests from the host, you can add `ports: ["5432:5432"]` locally.
- Each backend waits for `pg_isready` (`depends_on … condition: service_healthy`, spec 0037). Startup does not depend on `restart: always`. Liquibase creates the schema at backend startup.

Keep SELinux relabel flags on all bind mounts, including new ones. Use `:z` and, for `database_data`, `:Z`. Without them, rootless Podman on RHEL or Fedora with SELinux gives `Permission denied`. PostgreSQL repeats `chown` and the backend cannot write `target/` or start Liquibase. Docker ignores the flags on hosts without SELinux.

### Containers and versions

Container names are `dev_frontend`, `dev_backend`, `dev_proxy`, `frontend`, `backend`, `agent` (profile `agent`) and `postgresql`. Use `docker logs -f dev_backend` for logs and `docker exec -it postgresql psql -U postgres -d arbitaja` for SQL.

Pin each base image to an exact version. Use full names (`docker.io/library/…`) where Podman lacks short-name aliases. Keep the JDK image and Maven wrapper for each backend build. Get the Maven version from `.mvn/wrapper/maven-wrapper.properties`.

For image or `.github/dependabot.yml` changes, follow the [version policy and Docker filter checks](../../docs/contributing.md#updating-dependencies) (`decisions/0021.*`, `decisions/0034.*`). See [security updates](../../docs/security.md#keeping-dependencies-up-to-date) for repository settings.

## Routing invariant

Compose gives nginx and Spring the same `SERVER_PORT`, `SERVER_BASE_PATH` and `API_DOCS_ENDPOINT`. nginx sources `docker-build/19-backend.envsh` before template expansion. Keep health checks and the public cookie path consistent with [`docs/operations/deployment.md`](../../docs/operations/deployment.md#routing).

- Each nginx configuration replaces `/api` with the internal context path. Keep controller paths free of this prefix (`/v2/...`, `/login-user`, `/health`).
- New paths work at `/api/<path>` without nginx changes. Check `app.public-apis` and CORS.
- In each profile, keep the 5 MiB limit on the exact agent outcomes path. Give the nested location its own `proxy_pass`.
