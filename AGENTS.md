# AGENTS.md

Keep agent documents in `.ai/`. Use only links in `.claude/` (decision 0009).

| When | Read |
| :--- | :--- |
| First | `.ai/rules/documentation.md` for pages, specs and decisions |
| Each file | All `.ai/rules/*.md` with matching `paths:` |
| Task matches a skill description | `.ai/skills/*/SKILL.md` |

Claude Code uses `.claude/rules` and `.claude/skills`.

Areas include `contracts`, `backend-` (hexagonal, pam, competition, scoring, common, testing), `frontend` (routes, competition, accounts), `database`, `database-model`, `agent` (Go) and `deployment`. Pages also match `*-reference.md`.

## Project

Arbitaja records scores for the Estonian national vocational competition (WorldSkills Estonia). Admins set up competitions, competitors and criteria. The competition page, personal API keys (`POST /v2/scoring/history`) and Go agents add scores to each criterion's append-only history.

```text
app/backend/   Spring Boot, Java 25, Maven wrapper, hexagonal modules
app/frontend/  Vue 3, Vite, TypeScript, Pinia, Bootstrap
app/agent/     Go (standalone or built-in)
docs/README.md shared reference
```

See [startup](docs/contributing.md#running-it). For API changes, follow [the API procedure](docs/contributing.md#changing-the-api).

## Conventions

- Use `feat/<issue>-<desc>`, `fix/<desc>` or `refactor/<desc>`. Target `devel` for PRs. Keep `main` for releases.
- Prefix short commit summaries with `feat:`, `fix:`, `refacto:`, `docs:` or `maintain:`.

## Checks before finishing

Run `quality-check`.

| Change | Check |
| :--- | :--- |
| Backend Java | `cd app/backend && ./mvnw test` |
| Controllers, persistence | `cd app/backend && ./mvnw verify` (E2E needs PostgreSQL) |
| Frontend | `cd app/frontend && npm run build` and applicable [permission tests](docs/contributing.md#permission-and-role-checks) |
| Go | See `.ai/rules/agent.md` |
| Markdown | [Run markdownlint and render each changed Mermaid diagram](docs/README.md#writing-a-page) |
| Running feature | Try it in the dev stack. |
