# Documentation, specs and decisions

This file has no `paths:` frontmatter, so it loads in every session. Follow it for every change, however small.

## Where things live

`AGENTS.md` lists the folders and how they load. Specs and decision records are named `NNNN.status.short-name.md`:

- **Applies:** decisions `accepted`; specs `ready` and `in-progress`.
- **History only:** decisions `superseded`, specs `done` and `dropped`, all in their folder's `inactive/` (`decisions/0022.*`).
- **Not decided yet:** decisions `proposed`; specs `draft`.

When a status changes, rename the file, update the folder's index and move it in or out of `inactive/` (see `.ai/specs/README.md`, `.ai/decisions/README.md`). Refer to records by number (`decisions/0003.*`).

## `docs/` and `.ai/`: one place per fact

`docs/` is for people **and** agents (see `decisions/0008.*`). `docs/README.md` indexes it and describes the page format.

| Kind of content | Lives in |
| :--- | :--- |
| What the system does and how to use, run and integrate with it: permissions, visibility, delete rules, env settings, public paths, the scoring API contract, the ERD | `docs/` |
| How the code is built and how to change it: layout, layering, tests, conventions, pitfalls | `.ai/rules/`, `AGENTS.md` |
| What to build next | `.ai/specs/` |
| Why, and the risk of changing it | `.ai/decisions/` |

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
| Liquibase schema changesets | `docs/database/database-erd.dbml` |
| error messages and status codes | `docs/troubleshooting.md` |
| branches, commit style, test commands | `docs/contributing.md` |

After updating a page, set its `Checked against code` date. A new page goes in `docs/README.md` and in this map.

## Formatting and diagrams

All Markdown here (`docs/`, `.ai/`, `AGENTS.md`, READMEs) follows the `markdown-standards` skill, and diagrams follow the `mermaid-diagrams` skill. Use Mermaid, not draw.io, in `docs/`: agents can read Mermaid text but not the compressed `.drawio.svg` payload. Before finishing, run the two checks listed in `docs/README.md` (markdownlint with `.markdownlint-cli2.jsonc`, and rendering each changed diagram). `npx`/local Node isn't needed; both run in Docker.

## Before you change anything

1. Read the rules for the area (they load by path; for a new area, read the closest one), and the `docs/` page for it from the map above.
2. Check `.ai/specs/*.ready.*` and `*.in-progress.*` for a spec covering the work. If the user asks for something that has a spec, follow the spec and tell the user if the request differs from it.
3. If the change touches something with an `accepted` decision record (rules link them as `decisions/NNNN.*`), read the record. If your change goes against it, **stop and tell the user**: what the decision was, why it was made, what the record says the risk is, and ask whether to accept that risk. Don't override a decision silently.

## While and after you change it

- **Update the docs in the same change as the code.** A rule or page that describes old behaviour is worse than none, because agents trust it. When you rename, remove or change behaviour, fix every rule, `docs/` page, README and spec that mentions it (search for the old name).
- **Don't copy a fact that has a `docs/` page into a rule; link it.** Two copies drift.
- **If the docs and the code disagree, the code is the truth.** Fix the doc, and tell the user it was wrong.
- **Record a decision** in `.ai/decisions/` when you choose between real alternatives that a later agent might undo without knowing why: a behaviour that looks like a bug but is intended, a safety check, a trade-off the user accepted, or a constraint from outside the code. Link it from the rule that describes the behaviour (`see decisions/NNNN.*`).
- **Changing a decision:** don't edit its reasoning to fit. Write a new `accepted` record that says what changed and that the user accepted the risk, then rename the old one to `.superseded.`, move it to `.ai/decisions/inactive/`, and put `Superseded by: NNNN` in its header.
- **Update the spec** you worked from: tick off what's done, note deviations, and rename it to its new status, moving it to `inactive/` when it is `done` or `dropped` (see `.ai/specs/README.md`).
- Keep rules descriptive and short: what is true now and what to do. History and reasons go in decision records, not in rules.

## Why these documentation rules exist

These are decisions too; change them only with the user's agreement. Reasons and risks: `decisions/0008.*` (facts live once, in `docs/`), `0009.*` (`.ai/` with `.claude/` links), `0022.*` (`inactive/` folders), `0036.*` (small always-loaded docs, docs change with code, status in names, asking before going against a decision).
