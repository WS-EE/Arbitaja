# AGENTS.md

Entry file for coding agents (Claude Code, Codex and others). All agent docs live in `.ai/` (`decisions/0009.*`); keep `.claude/` as links only.

## How the agent docs load

| Path | What it is | Claude Code | Other agents |
| :--- | :--- | :--- | :--- |
| `AGENTS.md` | this file | imported by `.claude/CLAUDE.md` | read it first |
| `.ai/rules/*.md` | one rule per area | via the `.claude/rules` symlink: by `paths:`; `documentation.md` always | read `documentation.md`, then the rules whose `paths:` match your files |
| `.ai/skills/*/SKILL.md` | reusable workflows | via the `.claude/skills` symlink | read one when its description fits |
| `.ai/specs/`, `.ai/decisions/` | planned work and decision records | when a rule says so | the same |

Area rules: `backend-hexagonal` (pam, competition, scoring modules), `backend-common` (entry point, `common/`, login and API-key adapters, `application.yaml`), `backend-testing`, `frontend`, `database`, `agent` (Go scoring agent), `deployment`, `documentation` (always loaded: docs, specs, decisions, and the code-to-`docs/` map).

Before and with every change, follow `.ai/rules/documentation.md`: read the area's rules, specs and decisions first, and update the docs in the same change.

## Project

Arbitaja is the scoring system for the Estonian national vocational competition (WorldSkills Estonia). Admins create competitions, competitors and scoring criteria; points are recorded per criterion as append-only **scoring history**, from the competition page, through `POST /v2/scoring/history` with a personal API key, or by the Go **scoring agent** (`app/agent/`). The backend (`com.arbitaja.backend`, Spring Boot, Java 25) is hexagonal: modules `pam`, `competition`, `scoring`, plus `common/`. The frontend is Vue 3 + TypeScript. nginx strips `/api` before the backend, so controllers map `/v2/...`, `/login-user`, `/logout`, `/health`.

```text
app/backend/     Spring Boot, Maven wrapper; src/{main,unitTest,integrationTest,e2eTest,architectureTest}
app/frontend/    Vue 3 + Vite + TypeScript, Pinia, Bootstrap
app/agent/       the Go scoring agent (own Dockerfile, not in compose)
app/docker-build/, app/docker-compose.yaml   profiles dev, prod; copy app/.env-example to app/.env
docs/            reference for people and agents; index in docs/README.md
```

Dev stack: `cd app && docker compose --profile dev up -d`, then app `http://localhost:3000/`, API `/api/...`, Swagger `/swagger`. Per-area commands are in the area rules and `docs/contributing.md`.

## Conventions

- Commits: `feat:`, `fix:`, `refacto:`, `docs:`, `maintain:` plus a short summary. Branches `feat/<issue>-<desc>`, `fix/<desc>`, `refactor/<desc>`. PRs target **`devel`**; `main` is the release branch.
- Changing an API: follow `docs/contributing.md` (keep DTO names stable, `npm run generate:api`, update `src/services/api.ts`, `app.public-apis` if public).

## Checks before finishing

The `quality-check` skill runs these. Run the ones that match what changed:

| Changed | Command |
| :--- | :--- |
| backend Java | `cd app/backend && ./mvnw test` (unit + architecture, no DB) |
| backend controllers, persistence | `cd app/backend && ./mvnw verify` (E2E need PostgreSQL) |
| frontend | `cd app/frontend && npm run build` (no linter or test suite) |
| agent (Go) | see `.ai/rules/agent.md` |
| any Markdown | `docker run --rm -v "$PWD:/w" -w /w davidanson/markdownlint-cli2:v0.17.2` |
| a Mermaid diagram | `docker run --rm -v "$PWD:/data" minlag/mermaid-cli:11.4.2 -i /data/<file>.md -o /tmp/check.md` |
| a running feature | try it in the dev stack |
