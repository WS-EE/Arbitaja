# Documentation, specs and decisions

This file has no `paths:` frontmatter, so it loads in every session. Follow it for every change, however small.

## Where things live

`AGENTS.md` lists the folders and how they load. Specs and decision records are named `NNNN.status.short-name.md`:

- **Applies:** decisions `accepted`; specs `ready` and `in-progress`.
- **History only:** decisions `superseded`, specs `done` and `dropped`, all in their folder's `inactive/` (`decisions/0022.*`).
- **Not decided yet:** decisions `proposed`; specs `draft`.

When a status changes, rename the file, update the folder's index and move it in or out of `inactive/` (see `.ai/specs/README.md`, `.ai/decisions/README.md`). Refer to records by number (`decisions/0003.*`).

## `docs/` and `.ai/`: one place per fact

`docs/` (indexed in `docs/README.md`) holds what the system does and how to use, run and integrate with it, for people **and** agents (`decisions/0008.*`). `.ai/rules/` and `AGENTS.md` hold how the code is built and changed; `.ai/specs/` what to build next; `.ai/decisions/` why, and the risk of changing it.

A rule that needs a reference fact links to the `docs/` page instead of copying it. `docs/` isn't loaded automatically, so use this map to find the page for the code you touch:

| When you change… | Read first and update after |
| :--- | :--- |
| deletes, or an `EntityInUseException` message | `docs/admin/deleting-things.md` |
| `PermissionCode`, a `@Requires*Permission` annotation, seeded roles, the admin route guard | `docs/admin/users-roles-permissions.md` |
| competition fields, `score_showtime` or `publish_scores` handling, the dashboard, admin competition screens | `docs/admin/running-a-competition.md`, `docs/judge/recording-points.md` |
| `POST /v2/scoring/history` (controller, DTOs, `ApiKeyAuthenticationFilter`, `RecordScoringHistoryService`), or the API key endpoints and settings. Outside scripts depend on them. | `docs/app/add_history.md`, `docs/security.md` |
| the agent API (`AgentApiControllerV2`, its DTOs, `GetAgentAssignmentService`, `ReportCheckOutcomesService`, agent keys), checks, holds, closing agent scoring. Agents depend on them. | `docs/app/scoring-agents.md`, `docs/security.md`, `docs/judge/recording-points.md` |
| `app/agent/**` (the Go agent, its configuration, its image), `.github/workflows/agent-release.yml` (its released binaries) | `docs/operations/scoring-agent.md`, `docs/app/scoring-agents.md` |
| score history, corrections, deleting scores, archiving, deleted competitions, the purge | `docs/admin/running-a-competition.md`, `docs/admin/deleting-things.md`, `docs/judge/recording-points.md`, `docs/operations/maintenance.md` |
| `app.public-apis`, `SecurityConfig`, the permission aspects, cookies, CORS | `docs/security.md` |
| `.env-example`, `application.yaml`, `dev.env` | `docs/operations/configuration.md` |
| `docker-compose.yaml`, `docker-build/**`, `/health` | `docs/operations/deployment.md`, `docs/operations/maintenance.md` |
| Liquibase schema changesets | `docs/database/README.md`, `docs/database/database-erd.dbml` |
| error messages and status codes | `docs/troubleshooting.md` |
| branches, commit style, test commands | `docs/contributing.md` |
| anything people or scripts notice: a public API, a message or status code, a screen, a setting | `docs/release-notes.md` (Unreleased; **Breaking** when a script or habit stops working) |

After updating a page, set its `Checked against code` date. A new page goes in `docs/README.md` and in this map.

## Formatting and diagrams

Markdown follows the `markdown-standards` skill, diagrams the `mermaid-diagrams` skill (Mermaid, not draw.io, in `docs/`). Before finishing, run markdownlint and render each changed diagram (commands in `AGENTS.md`).

## Before you change anything

1. Read the area's rules and its `docs/` page from the map above.
2. Check `.ai/specs/*.ready.*` and `*.in-progress.*` for a spec covering the work; follow it and tell the user where the request differs.
3. Read the `accepted` decision records the rules link (`decisions/NNNN.*`). If your change goes against one, **stop and tell the user** what it decided, why, and the risk it names, and ask whether to accept that risk.

## While and after you change it

- **Update the docs in the same change as the code**: every rule, `docs/` page, README and spec that mentions what you renamed, removed or changed (search for the old name). Stale docs are worse than none.
- **Link facts that have a `docs/` page; don't copy them** into rules.
- **If the docs and the code disagree, the code is the truth.** Fix the doc and tell the user.
- **Record a decision** when you choose between real alternatives a later agent might undo: intended behaviour that looks like a bug, a safety check, an accepted trade-off, an outside constraint. Link it from the rule (`see decisions/NNNN.*`).
- **Changing a decision:** write a new `accepted` record saying what changed and that the user accepted the risk; rename the old one `.superseded.`, move it to `inactive/`, set `Superseded by: NNNN`.
- **Update the spec** you worked from: tick off what's done, note deviations, rename it to its new status.
- Keep rules short: what is true now and what to do. Reasons go in decision records.

These documentation rules are decisions too; change them only with the user's agreement (`decisions/0008.*`, `0009.*`, `0022.*`, `0036.*`).
