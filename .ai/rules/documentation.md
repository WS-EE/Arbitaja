# Documentation, specs and decisions

This file has no `paths:` frontmatter, so it loads in every session. Follow it for every change, however small.

## Where things live

| Folder | What it holds | Loaded |
| :--- | :--- | :--- |
| `AGENTS.md` | project overview, commands, checks, how the agent docs load | always |
| `.ai/rules/*.md` | how each area works today and the rules for changing it | when you touch files matching the rule's `paths:` |
| `.ai/specs/` | what to build next: one file per feature or change; finished and dropped specs are in `.ai/specs/inactive/` | the `ready` and `in-progress` ones, before working in their area |
| `.ai/decisions/` | why things are the way they are, and the risk of changing them; superseded records are in `.ai/decisions/inactive/` | the `accepted` ones a rule links to, before changing that area |
| `.ai/skills/` | reusable workflows: formatting, diagrams, task lists, rules, review, security, quality check | when a skill's description fits the task |

`.ai/` is the only source (`decisions/0009.*`). `.claude/` holds nothing but links for Claude Code: `CLAUDE.md` imports `AGENTS.md`, and `rules` and `skills` are symlinks to `.ai/`. Add and edit files in `.ai/` only. Rules stay `.md` files with `paths:` frontmatter, because that is the format Claude Code loads; see the `repository-rules-guide` skill.

Specs and decision records are named `NNNN.status.short-name.md`. The status in the name tells you whether a file applies without opening it:

- **Applies:** decisions `accepted`; specs `ready` and `in-progress`.
- **History only:** decisions `superseded`, and specs `done` and `dropped`. They live in the `inactive/` folder of `.ai/decisions/` and `.ai/specs/` (`decisions/0022.*`). Read these only to learn why something changed.
- **Not decided yet:** decisions `proposed`; specs `draft`.

When a status changes, rename the file and update the folder's index; a spec that becomes `done` or `dropped`, or a decision that becomes `superseded`, also moves to its folder's `inactive/` (a reopened spec moves back). Refer to records by number (`decisions/0003.*`) so references survive the rename.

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

These are decisions too. Change them only with the user's agreement.

- **Agent docs live in `.ai/`, split into path-scoped rules, and `.claude/` only links to them** (`decisions/0009.*`, which supersedes `0001.*`): one source serves every agent tool, and Claude Code still loads only what matters for the files it touches. If a rule's `paths:` don't match the files it describes, or a `.claude/` link breaks, agents never see the rule, so check the globs when you move code and keep the links.
- **Docs are updated in the same change as the code:** agents act on the docs without re-deriving everything. During the hexagonal refactor, stale docs (an old `api/v1/` endpoint value, the claim that `/health` needed a login) sent work in the wrong direction. Docs that lag behind the code cause wrong changes, not just confusion.
- **Reference facts live once, in `docs/`, and rules link to them** (`decisions/0008.*`): both audiences read the same text, so it can't drift into two versions. The risk is that an agent misses a fact it no longer sees in a rule, which is why the area map above is in this always-loaded file.
- **The status is in the file name:** an agent can see from `ls` which specs and decisions apply, without opening finished or superseded files and mistaking them for current rules.
- **Inactive files move to `inactive/`** (`decisions/0022.*`): every `done` or `dropped` spec and every `superseded` decision moves there in the change that gives it that status, so the main folders list only what applies or is still to be decided. A decision replaced only in part stays `accepted` with `Partly superseded by:` until nothing of it applies. The two READMEs give a check that shows any file in the wrong folder.
- **Reasons go in decision records, and a change against one asks the user first:** several behaviours here look wrong but are deliberate, such as deletes that refuse instead of cascading, or the protected `user` role. Without the reason, a future agent "fixes" them and brings back the bug or data loss they prevent. Asking the user turns a silent regression into an informed choice.
