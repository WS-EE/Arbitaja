# Documentation, specs and decisions

Always apply these rules. Get user approval to change them (decisions 0008, 0009, 0022, 0036, 0047).

## Before a change

1. Read all applicable rules and mapped pages in full. For lookups only, use [`python3 .ai/tools/section.py PAGE [HEADING]`](../../docs/contributing.md#find-a-section).
2. Read and follow applicable specs (`ready` or `in-progress`). Report conflicts with the request.
3. Read each linked `accepted` decision in full. On conflict, **stop**. Explain the decision, reason and risk. Get user acceptance of the risk first.

## Records

Use `NNNN.status.short-name.md`. Refer by number (`decisions/0003.*`).

| Status | `.ai/decisions/` | `.ai/specs/` |
| :--- | :--- | :--- |
| Applies | `accepted` | `ready`, `in-progress` |
| Pending | `proposed` | `draft` |
| History (`inactive/`) | `superseded` | `done`, `dropped` |

On status change, rename and move as necessary. Update the folder's `README.md` index.

## Reference pages

[docs/](../../docs/README.md) gives behavior, operation and integration for people and agents. Pages do not load automatically. Use paths from `docs/`.

| Change | Read first and update |
| :--- | :--- |
| Deletes, `EntityInUseException` messages | `admin/deleting-things.md` |
| `PermissionCode`, `@Requires*Permission`, seeded roles, admin route guard | `admin/users-roles-permissions.md` |
| Competition fields, `score_showtime`, `publish_scores`, dashboard, competition admin screens | `admin/running-a-competition.md`, `judge/recording-points.md` |
| `POST /v2/scoring/history` (controller, DTOs, `ApiKeyAuthenticationFilter`, `RecordScoringHistoryService`), API key endpoints or settings | `app/add_history.md`, `security.md` |
| Agent API (`AgentApiControllerV2`, DTOs, `GetAgentAssignmentService`, `ReportCheckOutcomesService`, agent keys), checks, holds, scoring closure | `app/scoring-agents.md`, `security.md`, `judge/recording-points.md` |
| `app/agent/**`, agent configuration, image or binaries (`.github/workflows/agent-release.yml`) | `operations/scoring-agent.md`, `app/scoring-agents.md` |
| Score history, corrections, score deletion, archives, deleted competitions, purge | `admin/running-a-competition.md`, `admin/deleting-things.md`, `judge/recording-points.md`, `operations/maintenance.md` |
| `app.public-apis`, `SecurityConfig`, permission aspects, cookies, CORS | `security.md` |
| `.env-example`, `application.yaml`, `dev.env` | `operations/configuration.md` |
| `docker-compose.yaml`, `docker-build/**`, `/health` | `operations/deployment.md`, `operations/maintenance.md` |
| Liquibase schema | `database/README.md`, `database/database-erd.dbml` |
| Errors and status codes | `troubleshooting.md` |
| Branches, commits, test commands, token reports | `contributing.md` |
| Changes visible to users or scripts (API, messages, status codes, screens, settings) | `release-notes.md` under **Unreleased**. Use **Breaking** if scripts or usual procedures can fail. |

## With each change

- Search for old names. Update all affected rules, pages, READMEs and specs with the code. Correct discrepancies to match code. Tell the user.
- Set each updated page's `Checked against code` date. Add new pages here and in `docs/README.md`.
- Keep code rules short. Link to facts. Do not copy them. Record choices others could reverse, safeguards, trade-offs and external limits. Link to each decision.
- For a decision change, record the change and user risk acceptance in a new `accepted` record. Mark the old record `superseded`. Add `Superseded by: NNNN`. Move it to `inactive/`.
- Mark completed spec items. Record deviations. Update status.
- Follow `markdown-standards` and `mermaid-diagrams`. Use only Mermaid in `docs/`. Run the [Markdown and diagram checks](../../docs/README.md#writing-a-page).
