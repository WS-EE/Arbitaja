# Documentation, specs and decisions

This file has no `paths:` filter. Its rules always apply. Get user approval before changing them (`decisions/0008.*`, `0009.*`, `0022.*`, `0036.*`).

## Before you change anything

1. Read the applicable area rules and the pages in the table below.
2. Follow relevant `.ai/specs/*.ready.*` and `*.in-progress.*` specs. Tell the user about conflicts with the request.
3. Read the linked `accepted` records in `.ai/decisions/`. If a change conflicts with a decision, **stop**. Tell the user what the decision protects, why and what can fail. Continue only if the user accepts the risk.

## Where things live

`AGENTS.md` and `.ai/rules/` describe how to change the code. See `.ai/specs/` for plans and `.ai/decisions/` for reasons and risks.

Use `NNNN.status.short-name.md`. Refer to records by number (`decisions/0003.*`).

| Status | Decisions | Specs |
| :--- | :--- | :--- |
| Applies | `accepted` | `ready`, `in-progress` |
| Pending | `proposed` | `draft` |
| History only (`inactive/` in each folder) | `superseded` | `done`, `dropped` |

For each status change, rename the file. Move it into or out of `inactive/` as necessary. Update the index in `.ai/specs/README.md` or `.ai/decisions/README.md`.

## Reference pages

[docs/](../../docs/README.md) describes system behavior, operation and integration for people and agents. Link to each fact from rules. Do not copy it. Pages do not load automatically. Paths below start at `docs/`.

| Change | Read first and update |
| :--- | :--- |
| Deletes, `EntityInUseException` messages | `admin/deleting-things.md` |
| `PermissionCode`, `@Requires*Permission`, seeded roles, admin route guard | `admin/users-roles-permissions.md` |
| Competition fields, `score_showtime`, `publish_scores`, dashboard, competition admin screens | `admin/running-a-competition.md`, `judge/recording-points.md` |
| Script contract for `POST /v2/scoring/history` (controller, DTOs, `ApiKeyAuthenticationFilter`, `RecordScoringHistoryService`), API key endpoints or settings | `app/add_history.md`, `security.md` |
| Agent contract (`AgentApiControllerV2`, DTOs, `GetAgentAssignmentService`, `ReportCheckOutcomesService`, agent keys), checks, holds, closure of agent scoring | `app/scoring-agents.md`, `security.md`, `judge/recording-points.md` |
| `app/agent/**`, agent configuration, image or binaries (`.github/workflows/agent-release.yml`) | `operations/scoring-agent.md`, `app/scoring-agents.md` |
| Score history, corrections, score deletion, archives, deleted competitions, purge | `admin/running-a-competition.md`, `admin/deleting-things.md`, `judge/recording-points.md`, `operations/maintenance.md` |
| `app.public-apis`, `SecurityConfig`, permission aspects, cookies, CORS | `security.md` |
| `.env-example`, `application.yaml`, `dev.env` | `operations/configuration.md` |
| `docker-compose.yaml`, `docker-build/**`, `/health` | `operations/deployment.md`, `operations/maintenance.md` |
| Liquibase schema changesets | `database/README.md`, `database/database-erd.dbml` |
| Errors and status codes | `troubleshooting.md` |
| Branches, commits, test commands | `contributing.md` |
| Changes visible to users or scripts (API, messages, status codes, screens, settings) | `release-notes.md` under **Unreleased**. Use **Breaking** if scripts or usual procedures can fail. |

## While and after you change it

- Search for old names. Update all affected rules, pages, READMEs and specs **with the code**. If they disagree, correct the documentation to match the code. Tell the user.
- Set each updated page's `Checked against code` date. Add new pages to `docs/README.md` and the table above.
- Keep rules short. Link to decisions for reasons (`see decisions/NNNN.*`). Record choices between alternatives that others could reverse (unusual behavior, safeguards, trade-offs, external constraints).
- To change a decision, write an `accepted` record with the change and the user's risk acceptance. Mark the previous record `superseded`. Add `Superseded by: NNNN`. Move the record to `inactive/`.
- Mark completed items in the spec. Record deviations. Update its status.
- Follow `markdown-standards` and `mermaid-diagrams`. Use only Mermaid for diagrams in `docs/`. Run markdownlint. Render each changed diagram (commands in `AGENTS.md`).
