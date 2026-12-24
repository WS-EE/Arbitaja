# AGENTS.md

Keep agent documentation in `.ai/`. Use only links in `.claude/` (`decisions/0009.*`).

## How the agent docs load

1. Always read `.ai/rules/documentation.md` first. Follow its instructions for `.ai/specs/` and `.ai/decisions/`.
2. Read each `.ai/rules/*.md` file whose `paths:` match your files. Claude Code loads these rules through `.claude/rules`.
3. Read `.ai/skills/*/SKILL.md` when its description matches the task. Claude Code uses `.claude/skills`.

Backend rules are `backend-hexagonal` (`pam`, `competition`, `scoring`), `backend-common` (entry point, `common/`, login and API key adapters, `application.yaml`) and `backend-testing`. Other rules are `frontend`, `database`, `agent` (Go), `deployment` and `documentation`.

## Project

Arbitaja records scores for the Estonian national vocational competition (WorldSkills Estonia). Admins create competitions, competitors and criteria. The competition page, personal API keys (`POST /v2/scoring/history`) and Go agents add scores to the append-only history for each criterion.

```text
app/backend/     com.arbitaja.backend, hexagonal Spring Boot, Java 25, Maven wrapper
                 src/{main,unitTest,integrationTest,e2eTest,architectureTest}
app/frontend/    Vue 3, Vite, TypeScript, Pinia, Bootstrap
app/agent/       Go scoring agent (standalone or built-in)
app/docker-build/, app/docker-compose.yaml   dev, prod, optional agent
docs/README.md   reference index for people and agents
```

Copy `app/.env-example` to `app/.env`. Run `cd app && docker compose --profile dev up -d`. Open `http://localhost:3000/` or `/swagger`. nginx removes `/api` before routing to `/v2/...`, `/login-user`, `/logout` or `/health`.

## Conventions

- Use branches `feat/<issue>-<desc>`, `fix/<desc>` or `refactor/<desc>`. Target **`devel`** for PRs. Reserve `main` for releases.
- Start commit summaries with `feat:`, `fix:`, `refacto:`, `docs:` or `maintain:`. Keep them short.
- For API changes, follow [the API procedure](docs/contributing.md#changing-the-api). Keep DTO names stable. Regenerate types (`npm run generate:api`). Update `src/services/api.ts` and, for public endpoints, `app.public-apis`.

## Checks before finishing

Run the applicable checks from the `quality-check` skill. See the area rules and `docs/contributing.md` for details.

| Change | Check |
| :--- | :--- |
| Backend Java | `cd app/backend && ./mvnw test` (unit and architecture, no DB) |
| Controllers, persistence | `cd app/backend && ./mvnw verify` (E2E needs PostgreSQL) |
| Frontend | `cd app/frontend && npm run build` and applicable [permission and role checks](docs/contributing.md#permission-and-role-checks) |
| Go agent | See `.ai/rules/agent.md` |
| Markdown | `docker run --rm -v "$PWD:/w" -w /w davidanson/markdownlint-cli2:v0.17.2` |
| Mermaid | `docker run --rm -v "$PWD:/data" minlag/mermaid-cli:11.4.2 -i /data/<file>.md -o /tmp/check.md` |
| Running feature | Try it in the dev stack. |
