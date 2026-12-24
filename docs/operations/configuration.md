# Configuration

Audience: operators · Describes: `app/.env-example`, `app/docker-compose.yaml`, `app/backend/src/main/resources/application.yaml`, `app/backend/dev.env`, `common/security/SecurityConfig`, `common/config/StartupSafetyChecks`, `common/config/SeedChangeLogCustomizer`, `pam/adapter/config/ApiKeySettingsConfig`, `*/adapter/config/*DeletedDataConfig`, `scoring/adapter/config/BuiltinAgentSettingsConfig` · Checked against code: 2026-12-24

Copy `app/.env-example` to **`app/.env`** and edit it. Docker Compose passes the file to the backend and the database. Git ignores this file. Never commit it.

The development frontend image copies `app/.env`. The production build receives only `VITE_APP_BASE_URL` and `VITE_APP_API_ENDPOINT` as build arguments. It writes these two values to a separate `.env` file for Vite. Rebuild the frontend after you change either value.

## Required settings (in `.env-example`)

| Variable | Used by | Meaning | Default in `.env-example` | Change for production? |
| :--- | :--- | :--- | :--- | :--- |
| `POSTGRES_DB` | database, backend | database name | `arbitaja` | optional |
| `POSTGRES_USERNAME` | backend | database user the backend logs in as | `postgres` | **Leave as `postgres`** (see below) |
| `POSTGRES_PASSWORD` | database, backend | password for that user, set when the database is first created | `VeryTrickyPassword` | **yes** |
| `POSTGRES_URL` | backend | database `host:port`. It is **not** a JDBC URL. | `db:5432` | no, inside Docker |
| `VITE_APP_BASE_URL` | frontend build, backend CORS, OpenAPI | the public address of the site, ending in `/` | `http://localhost:3000/` | **yes**: `https://yourdomain.ee/` |
| `VITE_APP_API_ENDPOINT` | frontend build, OpenAPI | API path prefix. Must be exactly `api/`, matching the nginx `location /api/`. | `api/` | no |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | database seed | the first admin account | `admin` / `arbitaja` | **yes**, before the first start: at least 12 characters, or the backend won't start |
| `APP_REMEMBER_ME_KEY` | backend | the secret that signs the "remember me" login cookie | `ChangeMeToARandomSecret` | **yes**: at least 32 random characters (`openssl rand -base64 48`), or the backend won't start |

Notes:

- **The `VITE_*` values are built into the frontend.** After changing them, rebuild: `docker compose --profile prod build frontend`.
- **The backend refuses unsafe settings in production.** With `APP_ENVIRONMENT` unset (production), it stops at startup with `APPLICATION FAILED TO START`, naming the setting, when:
  - `APP_REMEMBER_ME_KEY` is missing, shorter than 32 characters, or the example value
  - `ADMIN_PASSWORD` is shorter than 12 characters or a default (`admin`, `arbitaja`), checked only on the first start, while the admin doesn't exist yet

  So the example `.env` doesn't start in production until you change both.
- **The server creates the first administrator only once.** A change to `ADMIN_USERNAME` or `ADMIN_PASSWORD` after installation has no effect on that account. Change the password in the application. On a new production installation, the administrator can use a sample account name. In development and tests, use a different name for each account.
- **`POSTGRES_USERNAME`.** The database container creates its superuser from `POSTGRES_USER`, which the `.env` file doesn't set, so the superuser is always `postgres`. Setting `POSTGRES_USERNAME` to anything else makes the backend log in as a user that doesn't exist. To use another name, also add `POSTGRES_USER=<same name>` to `.env` before the first start.
- **`API_KEY` is gone.** Scripts record scores with personal API keys that users create in the app ([../app/add_history.md](../app/add_history.md)). If an old `.env` still sets `API_KEY`, the backend logs a warning at start-up and ignores it; remove the line.
- **Old `.env` files.** If an old file has `VITE_APP_API_ENDPOINT=api/v1/`, every request fails and the app hangs on "Loading backend". Change it to `api/` and rebuild the frontend.

## Optional backend settings

These have defaults in `application.yaml`. Add them to `.env` only to change them.

| Variable | Default | Meaning |
| :--- | :--- | :--- |
| `SERVER_PORT` | `8080` | Internal port of the backend. The public port stays the same. |
| `SERVER_BASE_PATH` | `/` | Internal path of the backend. Use `/` or a path such as `/arbitaja`. Start the path with a slash. Use letters, digits, periods, hyphens, underscores or tildes in each part. Keep the public API prefix `api/`. |
| `API_DOCS_ENDPOINT` | `/api-docs` | Path of the OpenAPI JSON in development, for example `/openapi` or `/specs/openapi`. Use a separate path with the same characters as `SERVER_BASE_PATH`. Omit the final slash. Use the same value for `npm run generate:api`. |
| `API_DOCS_ENABLED` | `false` | serve Swagger UI and the OpenAPI JSON. The dev profile sets `true` (needed for `npm run generate:api`); keep it off in production. |
| `SESSION_COOKIE_SECURE` | `true` | mark the session and remember-me cookies `Secure`, so browsers send them only over HTTPS. Set `false` only when the app is served over plain HTTP (the dev profile does; see [deployment.md](deployment.md#ssl-reverse-proxy)), or nobody can stay logged in. |
| `APP_ENVIRONMENT` | `production` | `production`, `dev` or `test`; anything else stops the backend. `dev` and `test` turn off the startup checks above (a missing remember-me key becomes a random one) and add the sample data: the `competitor` and `noRolesTestUser` accounts, a school, a competition and criteria. The dev profile, `dev.env` and the E2E tests set it; **leave it unset on a real server.** |
| `COMPETITOR_USERNAME`, `COMPETITOR_PASSWORD` | `competitor` / `123` | the sample competitor account (dev and test only) |
| `API_KEY_DEFAULT_LIFETIME_DAYS` | `90` | how long a new personal API key is valid when its creator picks no date |
| `API_KEY_MAX_LIFETIME_DAYS` | `365` | the longest lifetime a new key may have; a later expiry date gets `400` |
| `API_KEY_EXPIRY_WARNING_DAYS` | `14` | how many days before expiry a key shows "expires soon" |
| `API_KEY_MAX_ACTIVE_PER_USER` | `10` | how many active keys one user may have; one more gets `409` |
| `BUILTIN_AGENT_ENABLED` | `false` | `true` gives every competition the Server Built-in Agent, set up in the browser; start the stack with `--profile agent` too ([scoring-agent.md](scoring-agent.md#server-built-in-agent)). With it on, the backend refuses to start when it can't write the agent's `keys/` and `config/` folders. |
| `BUILTIN_AGENT_DIR` | `/run/arbitaja-agent` | where the backend and the agent find the agent's `keys/`, `config/` and `state/` folders; the compose file mounts the three volumes there in both containers |
| `DELETED_DATA_RETENTION_DAYS` | `90` | how many days a deleted competition or deleted scores can still be restored before the daily purge removes them for good ([maintenance.md](maintenance.md#the-purge-of-deleted-data)). At least 1, or the backend refuses to start. |

The four `API_KEY_*` values must be whole numbers above 0, with the default lifetime no longer than the maximum. Otherwise the backend refuses to start and logs which setting is wrong. `.env-example` lists them commented out.

Settings that only exist in `application.yaml`:

- `app.public-apis`: the paths that need no login; see [../security.md](../security.md)
- logging levels
- the database connection pool
- `app.deleted-data.purge-cron`: when the daily purge runs (default `0 30 3 * * *`, 03:30 in the server's time zone)
- `app.builtin-agent.server-url` (`BUILTIN_AGENT_SERVER_URL`): where the built-in agent reaches Arbitaja, `http://frontend:8080/api/`; the compose file sets `http://proxy/api/` for `backend-dev`
- `app.builtin-agent.reconcile-interval`: how often the backend checks the built-in agent's accounts, keys and files (default `PT5M`), also once at start-up

## Running the backend outside Docker

`app/backend/dev.env` holds values for running the backend on the host against Postgres on `localhost:5432`:

```bash
cd app/backend
set -a; . ./dev.env; set +a; ./mvnw spring-boot:run
```

The database container doesn't publish its port to the host by default. Add `ports: ["5432:5432"]` to the `db` service in a local compose override if you need this.
