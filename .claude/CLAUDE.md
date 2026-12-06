# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Area-specific details live in `.claude/rules/` and load automatically when working on matching files:
- `backend-hexagonal.md` — the hexagonal modules (pam, competition, scoring): layout, rules, permissions
- `backend-common.md` — entry point, `common/` (security config, health, errors, OpenAPI), login and API-key adapters, `application.yaml`
- `backend-testing.md` — test source sets, how to run each kind, coverage and mutation testing
- `frontend.md` — Vue 3 + TypeScript app, typed API client, auth store, routing
- `database.md` — Liquibase changelogs, seed data, data model
- `deployment.md` — Docker Compose profiles, nginx routing, environment variables

## Project

Arbitaja is a scoring/marking system for the Estonian national vocational competition (WorldSkills Estonia). Admins create competitions, assign competitors and scoring criteria, and points are recorded per criterion as **scoring history**, either by hand or pushed by external automation (curl/Ansible) using an API key. Results are shown as score-over-time charts and per-criterion tables. Non-admins see the score chart only up to the competition's `score_showtime`, and see per-criterion results only once `publish_scores` is set.

The backend (`com.arbitaja.backend`) is built as **hexagonal (ports & adapters)** modules. New backend code follows the same layout; see `.claude/rules/backend-hexagonal.md`.

## Repository layout

```
app/
  backend/                     Spring Boot 3.4, Java 21 (pom), Maven wrapper
    src/main/java/com/arbitaja/backend/
      ArbitajaBackendApplication.java   entry point
      pam/, competition/, scoring/      hexagonal modules
      common/                           security config, /health, ErrorResponse, OpenAPI, PagedResponse
    src/main/resources/
      application.yaml         all config, env-driven
      db.changelog/            Liquibase schema + seed data
    src/{unitTest,integrationTest,e2eTest,architectureTest}/java
    dev.env                    env values for running the backend outside Docker
  frontend/                    Vue 3 + Vite + TypeScript, Pinia, PrimeVue + Bootstrap
  docker-build/                Dockerfiles (dev/, prod/), nginx configs, postgres image
  docker-compose.yaml          profiles: dev, prod
  .env-example                 copy to app/.env
docs/
  app/add_history.md                     recording points from external tools (POST /api/v2/scoring/history)
  database/database-erd.dbml             ERD
```

## Backend in one paragraph

Three modules (`pam`: users, signups, roles, permissions; `competition`: competitions, competitors, schools; `scoring`: criteria, score history, dashboards) each have `core/` (domain, ports, application services) and `adapter/` (web in, persistence and security out). ArchUnit tests enforce the layering. Every endpoint is under `/v2/...`, apart from `/login-user`, `/logout` and `/health`.

## Common commands

Full stack (from `app/`, needs `app/.env`):
```bash
docker compose --profile dev build && docker compose --profile dev up -d    # http://localhost
docker compose --profile dev logs -f backend-dev
docker compose --profile prod build && docker compose --profile prod up -d  # :8080
```

Backend (from `app/backend`):
```bash
./mvnw compile
./mvnw test                         # unit + architecture tests (*Test.java), no DB needed
./mvnw verify                       # also *IT.java and *E2ETests.java (E2E need PostgreSQL) + JaCoCo reports
./mvnw test -Dtest=RecordScoringHistoryServiceTest            # single test class
./mvnw test -Dtest=RecordScoringHistoryServiceTest#methodName # single method
set -a; . ./dev.env; set +a; ./mvnw spring-boot:run           # run locally against Postgres on localhost:5432
```

Frontend (from `app/frontend`):
```bash
npm install
npm run dev              # Vite on :3000
npm run build            # type-check (vue-tsc) + vite build; type errors fail it
npm run type-check       # vue-tsc --noEmit only
npm run generate:api     # regenerate src/services/api-types.d.ts from a running backend's /api-docs
```
There is no linter or frontend test suite.

Dev URLs: app `http://localhost/`, API `http://localhost/api/...`, Swagger UI `http://localhost/swagger`, OpenAPI JSON `http://localhost/api-docs`.

## How the pieces connect

1. nginx sends `/api/*` to the backend **with the `/api` prefix stripped**, so controllers map `/v2/...`, `/health`, `/login-user` at the root. In dev, `/swagger` and `/api-docs` are also proxied.
2. The frontend's axios instance uses `baseURL = VITE_APP_BASE_URL + VITE_APP_API_ENDPOINT` (`http://localhost/` + `api/`) with `withCredentials: true`. All calls go through `apiClient` in `src/services/api.ts`.
3. Auth is a Spring Security **session cookie** from form login at `POST /login-user`. Requests are public only if their path is listed in `app.public-apis` in `application.yaml`; everything else needs a session.
4. Authorization uses **permission keys** (`ADMIN`, `VIEW_USERS`, `MANAGE_SCORING_CRITERIA`, …, from the `PermissionCode` enum). Controllers check them with `@RequiresPermission`-style annotations and AOP aspects, and the frontend checks the same keys from the current user's `permissions[]`.
5. Liquibase builds the schema and inserts seed data (permissions, roles, admin user) on startup. Hibernate `ddl-auto` is `none`.

## When changing an API

Change the backend DTO/controller (keep `@Operation` annotations and DTO class names stable; the frontend refers to schemas by name), then run `npm run generate:api` against a running backend, then update the typed wrapper in `app/frontend/src/services/api.ts`. If the endpoint must be reachable without login, also add its path to `app.public-apis`.

## Conventions

- Commit prefixes: `feat:`, `fix:`, `refacto:`, `docs:`, `maintain:`. The summary is a short description, and longer commits list several changes in one message.
- Branches: `feat/<issue>-<desc>`, `fix/<desc>`, `refactor/<desc>`, or descriptive names like `refactor-backend-to-hexagonal-architecture`. PRs target **`devel`** (the integration branch); `main` is the default/release branch on GitHub (`WS-EE/arbitaja`).
- The version string `devel-build` and the copyright text live in `app/frontend/src/config.ts`.
