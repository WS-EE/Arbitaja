# Configuration

Audience: operators · Describes: `app/.env-example`, `app/docker-compose.yaml`, `app/backend/src/main/resources/application.yaml`, `app/backend/dev.env`, `common/security/SecurityConfig`, `common/config/StartupSafetyChecks`, `common/config/SeedChangeLogCustomizer`, `pam/adapter/config/ApiKeySettingsConfig`, `*/adapter/config/*DeletedDataConfig`, `scoring/adapter/config/BuiltinAgentSettingsConfig` · Checked against code: 2026-12-24

Copy `app/.env-example` to **`app/.env`**. Edit the copy. Compose gives it to the backend and database. Git ignores it. Do not commit it.

The development frontend image copies `app/.env`. The production build takes only `VITE_APP_BASE_URL` and `VITE_APP_API_ENDPOINT` as arguments. It puts them in a separate `.env` for Vite. After a change to either `VITE_*` value, rebuild the frontend (`docker compose --profile prod build frontend` for production).

## Required settings (in `.env-example`)

| Variable | Used by | Meaning | Example default | Change for production? |
| :--- | :--- | :--- | :--- | :--- |
| `POSTGRES_DB` | database, backend | Database name | `arbitaja` | Optional |
| `POSTGRES_USERNAME` | backend | Database login | `postgres` | Keep `postgres` (see below) |
| `POSTGRES_PASSWORD` | database, backend | Database password at creation | `VeryTrickyPassword` | **Yes** |
| `POSTGRES_URL` | backend | Database `host:port` only. Do not use a JDBC URL. | `db:5432` | No (Docker) |
| `VITE_APP_BASE_URL` | frontend build, backend CORS, OpenAPI | Public site URL with final `/` | `http://localhost:3000/` | **Yes** (`https://yourdomain.ee/`) |
| `VITE_APP_API_ENDPOINT` | frontend build, OpenAPI | Exact prefix for the nginx `location /api/` | `api/` | No |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | database seed | First administrator | `admin` / `arbitaja` | **Yes**, before first start. Use a minimum of 12 password characters. |
| `APP_REMEMBER_ME_KEY` | backend | Secret to sign the “remember me” cookie | `ChangeMeToARandomSecret` | **Yes**. Use a minimum of 32 random characters (`openssl rand -base64 48`). |

Production stops with `APPLICATION FAILED TO START` and the setting name for these errors.

- `APP_REMEMBER_ME_KEY` is missing, too short or a published example.
- Before the first administrator exists, `ADMIN_PASSWORD` is missing, too short or a default (`admin`, `arbitaja`, `123`).

The server creates the first administrator once. Later changes to `ADMIN_USERNAME` or `ADMIN_PASSWORD` have no effect. Change the password in the app. A new production installation permits a sample account name for the administrator. Use distinct names in development and tests.

The database creates the superuser `postgres` because `.env` omits `POSTGRES_USER`. A different `POSTGRES_USERNAME` alone causes login failure. For another name, add `POSTGRES_USER=<same name>` before first start.

For older `.env` files, check these settings.

- If `API_KEY` is set, the backend logs a warning at startup and ignores the setting. Remove it. Use [personal API keys](../app/add_history.md) for scripts.
- Replace `VITE_APP_API_ENDPOINT=api/v1/` with the prefix `api/`. Rebuild the frontend. The previous path causes each request to fail at “Loading backend”.

## Optional backend settings

Add a variable to `.env` only to change its `application.yaml` default.

### Server and environment

| Variable | Default | Meaning |
| :--- | :--- | :--- |
| `SERVER_PORT` | `8080` | Internal backend port. The public port stays the same. |
| `SERVER_BASE_PATH` | `/` | Internal backend path, for example `/` or `/arbitaja`. Start with a slash. Use letters, digits, periods, hyphens, underscores or tildes in each part. Keep the public prefix `api/`. |
| `API_DOCS_ENDPOINT` | `/api-docs` | Development OpenAPI JSON path, for example `/openapi` or `/specs/openapi`. Use a separate path with the same characters as `SERVER_BASE_PATH`. Omit the final slash. Use this path for `npm run generate:api`. |
| `API_DOCS_ENABLED` | `false` | Swagger UI and OpenAPI JSON. The dev profile sets `true` for `npm run generate:api`. Keep it off in production. |
| `SESSION_COOKIE_SECURE` | `true` | `Secure` limits session and remember-me cookies to HTTPS. For [plain HTTP](deployment.md#ssl-reverse-proxy) only, set `false` as in dev. With `true` over HTTP, users lose their sessions. |
| `APP_ENVIRONMENT` | `production` | `production`, `dev` or `test`. Other values stop the backend. **Leave unset on a live server.** |
| `COMPETITOR_USERNAME`, `COMPETITOR_PASSWORD` | `competitor` / `123` | Sample account (dev and test only) |
| `BUILTIN_AGENT_ENABLED` | `false` | `true` adds the [Server Built-in Agent](scoring-agent.md#server-built-in-agent) to each competition except archived or deleted competitions. Configure it in the browser. Include `--profile agent` at startup. The backend must have write access to `keys/` and `config/` to start. |
| `BUILTIN_AGENT_DIR` | `/run/arbitaja-agent` | Compose mounts `keys/`, `config/` and `state/` here in the backend and agent containers. |
| `DELETED_DATA_RETENTION_DAYS` | `90` | Days to restore deleted scores or competitions before the [daily purge](maintenance.md#the-purge-of-deleted-data). Values below 1 prevent startup. |

The dev profile, `dev.env` and E2E tests set `APP_ENVIRONMENT`. The `dev` and `test` modes skip production checks and generate a random remember-me key if necessary. They add `competitor`, `noRolesTestUser`, a school, a competition and criteria.

### API key limits

| Variable | Default | Meaning |
| :--- | :--- | :--- |
| `API_KEY_DEFAULT_LIFETIME_DAYS` | `90` | Personal key lifetime in days if you omit the expiry date |
| `API_KEY_MAX_LIFETIME_DAYS` | `365` | Maximum key lifetime in days. A later expiry gives HTTP `400`. |
| `API_KEY_EXPIRY_WARNING_DAYS` | `14` | Days before expiry for the “expires soon” message on the profile |
| `API_KEY_MAX_ACTIVE_PER_USER` | `10` | Active personal and agent keys for each user, combined. One more gives HTTP `409`. |

The four `API_KEY_*` settings in `.env-example` are comments. Use positive integers. Keep the default lifetime at or below the maximum. The backend logs incorrect settings and stops.

### Other settings

Other settings in `application.yaml` include logging levels, the database connection pool and these properties.

- `app.public-apis` lists [public paths](../security.md).
- `app.deleted-data.purge-cron` schedules the daily purge (default `0 30 3 * * *`, 03:30 server time).
- `app.builtin-agent.server-url` (`BUILTIN_AGENT_SERVER_URL`) gives the agent its Arbitaja address, `http://frontend:8080/api/`. Compose uses `http://proxy/api/` for `backend-dev`.
- `app.builtin-agent.reconcile-interval` sets the interval between checks of agent accounts, keys and files (default `PT5M`). The backend also checks at startup.

## Running the backend outside Docker

Use `app/backend/dev.env` to run the backend on the host with PostgreSQL at `localhost:5432`.

```bash
cd app/backend
set -a; . ./dev.env; set +a; ./mvnw spring-boot:run
```

The database container does not publish its port by default. For host access, add `ports: ["5432:5432"]` to `db` in a local Compose override.
