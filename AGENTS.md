# AGENTS.md

Guidance for coding agents (Claude Code, Codex and others) working in this repository. All agent docs live in `.ai/`; see `.ai/decisions/0009.*`.

## How the agent docs load

| Path | What it is | Claude Code | Other agents |
| :--- | :--- | :--- | :--- |
| `AGENTS.md` | this file | loaded through `.claude/CLAUDE.md`, which imports it | read it first |
| `.ai/rules/*.md` | one rule per area | loaded through the `.claude/rules` symlink: rules with `paths:` frontmatter when you touch matching files, `documentation.md` always | read `documentation.md`, then every rule whose `paths:` match the files you change |
| `.ai/skills/*/SKILL.md` | reusable workflows (formatting, diagrams, review, quality check) | loaded through the `.claude/skills` symlink | read the skill when its description fits the task |
| `.ai/specs/`, `.ai/decisions/` | planned work and decision records; finished, dropped and superseded ones are in each folder's `inactive/` | read when a rule or this file says so | the same |

Keep `.claude/` as links only: put new rules and skills in `.ai/`, never in `.claude/`.

Area rules in `.ai/rules/`:

- `backend-hexagonal.md` — the hexagonal modules (pam, competition, scoring): layout, rules, permissions
- `backend-common.md` — entry point, `common/` (security config, health, errors, OpenAPI), login and API-key adapters, `application.yaml`
- `backend-testing.md` — test source sets, how to run each kind, coverage and mutation testing
- `frontend.md` — Vue 3 + TypeScript app, typed API client, auth store, routing
- `database.md` — Liquibase changelogs, seed data, data model
- `agent.md` — the Go scoring agent in `app/agent/`: layout, quoting and credential rules, tests
- `deployment.md` — Docker Compose profiles, nginx routing, environment variables
- `documentation.md` — always loaded: how to use and maintain the docs, specs and decision records

Skills in `.ai/skills/`: `markdown-standards`, `mermaid-diagrams`, `tasklist-management`, `repository-rules-guide`, `code-review`, `code-simplifier`, `security-check`, `quality-check`, `drawio-svg-diagrams`, `chrome-lite` (only when the user types `/chrome-lite`).

## Docs, specs and decisions: read first, update always

- **Before** changing anything, read the rules for the area, check `.ai/specs/` for a `ready` or `in-progress` spec covering the work, and read any `accepted` decision record (`.ai/decisions/`) the rules link to. The status is part of each file name (`NNNN.status.name.md`), so `ls` shows what applies. If a change goes against a decision, tell the user the risk the record names and get their agreement first.
- **Reference facts** (permissions, visibility, delete rules, env settings, public paths, the scoring API contract) live in `docs/` and are shared with people; the rules link there instead of repeating them. `rules/documentation.md` maps code areas to `docs/` pages.
- **With** every change, update the docs that describe it: rules, `docs/` pages, module READMEs, specs. Stale docs mislead the next agent.
- Write a decision record when you make a choice a later agent might undo without knowing why. Details and reasons are in `rules/documentation.md`.

## Project

Arbitaja is a scoring/marking system for the Estonian national vocational competition (WorldSkills Estonia). Admins create competitions, assign competitors and scoring criteria, and points are recorded per criterion as **scoring history**: through `POST /v2/scoring/history` with a personal API key (created on the user's profile) from external automation (curl/Ansible), with the **Add score** form on the competition page, or by a **scoring agent** that runs checks in the competition network (`app/agent/`, spec 0023). Scores can be corrected (append-only) and deleted within a lifecycle that ends with archiving, deleting and a purge (spec 0024). Results are shown as score-over-time charts and per-criterion tables. Who sees what, and when (`score_showtime`, `publish_scores`), is in `docs/admin/running-a-competition.md`.

The backend (`com.arbitaja.backend`) is built as **hexagonal (ports & adapters)** modules. New backend code follows the same layout; see `.ai/rules/backend-hexagonal.md`.

## Repository layout

```text
app/
  backend/                     Spring Boot 4.2, Java 25, Maven wrapper
    src/main/java/com/arbitaja/backend/
      ArbitajaBackendApplication.java   entry point
      pam/, competition/, scoring/      hexagonal modules
      common/                           security config, /health, ErrorResponse, OpenAPI, PagedResponse
    src/main/resources/
      application.yaml         all config, env-driven
      db.changelog/            Liquibase schema + seed data
    src/{unitTest,integrationTest,e2eTest,architectureTest}/java
    dev.env                    env values for running the backend outside Docker
  frontend/                    Vue 3 + Vite + TypeScript, Pinia, Bootstrap
  agent/                       the scoring agent: Go, one static binary, its own Dockerfile (not in the compose stack)
  docker-build/                Dockerfiles (dev/, prod/), nginx configs, postgres image
  docker-compose.yaml          profiles: dev, prod
  .env-example                 copy to app/.env
docs/                          shared reference for people and agents; index and page format in docs/README.md
  admin/                       running a competition, users/roles/permissions, deleting things
  judge/                       recording and checking points
  app/add_history.md           recording points from external tools (POST /api/v2/scoring/history), a public contract
  app/scoring-agents.md        the scoring agent API (/api/v2/scoring/agent/...), a public contract
  operations/                  configuration (.env), deployment, maintenance
  database/                    ERD (database-erd.dbml) + README
  security.md, troubleshooting.md, contributing.md
```

## Backend in one paragraph

Three modules (`pam`: users, signups, roles, permissions, audit, API keys; `competition`: competitions, competitors, schools, archiving and the purge; `scoring`: criteria, score history, dashboards, checks, agents and holds) each have `core/` (domain, ports, application services) and `adapter/` (web in, persistence and security out). ArchUnit tests enforce the layering. Every endpoint is under `/v2/...`, apart from `/login-user`, `/logout` and `/health`.

## Common commands

Full stack (from `app/`, needs `app/.env`):

```bash
docker compose --profile dev build && docker compose --profile dev up -d    # http://localhost:3000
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

Agent (from `app/agent`; Go runs in a container, see `.ai/rules/agent.md`):

```bash
docker run --rm -u 1000:1000 -e GOCACHE=/tmp/gocache -v "$PWD:/src" -w /src golang:1-bookworm go test -race ./...
docker build -t arbitaja-agent .
```

Dev URLs: app `http://localhost:3000/`, API `http://localhost:3000/api/...`, Swagger UI `http://localhost:3000/swagger`, OpenAPI JSON `http://localhost:3000/api-docs`.

## How the pieces connect

1. nginx sends `/api/*` to the backend **with the `/api` prefix stripped**, so controllers map `/v2/...`, `/health`, `/login-user` at the root. In dev, `/swagger` and `/api-docs` are also proxied.
2. The frontend's axios instance uses `baseURL = VITE_APP_BASE_URL + VITE_APP_API_ENDPOINT` (`http://localhost:3000/` + `api/`) with `withCredentials: true`. All calls go through `apiClient` in `src/services/api.ts`.
3. Auth is a Spring Security **session cookie** from form login at `POST /login-user`. Requests are public only if their path is listed in `app.public-apis` in `application.yaml`; everything else needs a session.
4. Authorization uses **permission keys** (`ACCESS_ADMIN_PANEL`, `VIEW_USERS`, `MANAGE_SCORING_CRITERIA`, …, from the `PermissionCode` enum; each is one operation on one object type) and the single CheckAccess function (spec `0005.*`). Controllers check them with `@RequiresPermission`-style annotations and AOP aspects, and the frontend checks the same keys from the current user's `permissions[]`.
5. Liquibase builds the schema and inserts seed data (permissions, roles, admin user) on startup. Hibernate `ddl-auto` is `none`.

## When changing an API

Change the backend DTO/controller (keep `@Operation` annotations and DTO class names stable; the frontend refers to schemas by name), then run `npm run generate:api` against a running backend (the dev stack and `dev.env` turn the API docs on; any other backend needs `API_DOCS_ENABLED=true`), then update the typed wrapper in `app/frontend/src/services/api.ts`. If the endpoint must be reachable without login, also add its path to `app.public-apis`.

## Conventions

- Commit prefixes: `feat:`, `fix:`, `refacto:`, `docs:`, `maintain:`. The summary is a short description, and longer commits list several changes in one message.
- Branches: `feat/<issue>-<desc>`, `fix/<desc>`, `refactor/<desc>`, or descriptive names like `refactor-backend-to-hexagonal-architecture`. PRs target **`devel`** (the integration branch); `main` is the default/release branch on GitHub (`WS-EE/arbitaja`).
- The version string `devel-build` and the copyright text live in `app/frontend/src/config.ts`.

## Checks before finishing

The `quality-check` skill runs these. Run the ones that match what changed:

| Changed | Check | Command |
| :--- | :--- | :--- |
| backend Java | unit and architecture tests | `cd app/backend && ./mvnw test` |
| backend Java (controllers, persistence) | integration and end-to-end tests (E2E need PostgreSQL) | `cd app/backend && ./mvnw verify` |
| frontend | type-check and build | `cd app/frontend && npm run build` |
| agent (Go) | vet, tests with the race detector, image build | see `.ai/rules/agent.md` |
| any Markdown | markdownlint (`markdown-standards` skill) | `docker run --rm -v "$PWD:/w" -w /w davidanson/markdownlint-cli2:v0.17.2` |
| a Mermaid diagram | render it (`mermaid-diagrams` skill) | `docker run --rm -v "$PWD:/data" minlag/mermaid-cli:11.4.2 -i /data/<file>.md -o /tmp/check.md` |
| a running feature | try it in the dev stack | `cd app && docker compose --profile dev up -d`, then `http://localhost:3000/` |

There is no frontend linter or test suite.
