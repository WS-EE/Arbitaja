# Arbitaja documentation

Audience: everyone · Describes: this folder · Checked against code: 2026-12-24

People and coding agents use this reference to operate Arbitaja and connect other systems. Each fact has one source. The rules in `.ai/rules/` link here.

See [AGENTS.md](../AGENTS.md) and `.ai/rules/` for code changes, `.ai/specs/` for plans and `.ai/decisions/` for reasons.

## Pages

| Page | Readers | Topics |
| :--- | :--- | :--- |
| [Competitions](admin/running-a-competition.md) | Admins | Setup, [public results](admin/running-a-competition.md#6-what-people-see-and-when), checks, archives and deletion |
| [Users and roles](admin/users-roles-permissions.md) | Admins | Signups, accounts, roles and [permission keys](admin/users-roles-permissions.md#permission-keys) |
| [Deletion](admin/deleting-things.md) | Admins | Conflicts, messages, alternatives, scores and competitions |
| [Points](judge/recording-points.md) | Judges | Score entry, corrections, **Score history** and **Checks** |
| [Score API](app/add_history.md) | Automation authors | `POST /api/v2/scoring/history` with curl, Ansible or scripts |
| [Agent API](app/scoring-agents.md) | Agent authors, reviewers | Assignments, outcomes and rules for `/api/v2/scoring/agent/…` |
| [Configuration](operations/configuration.md) | Operators | All `.env` and backend settings |
| [Deployment](operations/deployment.md) | Operators | Dev and prod profiles, routing, SSL proxy and health checks |
| [Maintenance](operations/maintenance.md) | Operators | Backups, upgrades, logs, purge, passwords and keys |
| [Scoring agent](operations/scoring-agent.md) | Operators | Installation, configuration and operation in the competition network |
| [Security](security.md) | Operators, reviewers | Public paths, cookies, personal and agent keys, scoring agents, CORS and [production checks](security.md#before-going-live) |
| [Troubleshooting](troubleshooting.md) | Everyone | Errors and causes |
| [Database](database/README.md) | Developers | Diagram (`database-erd.dbml`) and updates |
| [Contributing](contributing.md) | Developers | Branches, commits, pull requests and tests |
| [Release notes](release-notes.md) | Operators, automation authors, admins | Changes by release, breaking changes first |

The [development profile](operations/deployment.md#development) alone gives access to the generated API reference. Default paths are `/swagger` (Swagger UI) and `/api-docs` (OpenAPI JSON).

## Writing a page

Start each page with this header.

```text
Audience: <who> · Describes: <source files or settings> · Checked against code: YYYY-MM-DD
```

- List the applicable code under **Describes**. Compare the page with that code after each change. Correct differences in the page. Put the date of the last comparison under **Checked against code**.
- Write in plain English. Include exact terms for searches. For example, if a school still has people, Arbitaja rejects deletion (`409`).
- Keep agent instructions in `.ai/rules/`. Link to reasons in `.ai/decisions/NNNN.*`.
- Do not use screenshots. They become obsolete and are difficult to compare with code.
- Put Mermaid diagrams in the page as text for readers and agents. Follow `.ai/skills/mermaid-diagrams/SKILL.md`. Use a `---` title, emojis and `«stereotypes»` on nodes, light fills, top-to-bottom layout and final `classDef` styles.
- Follow `.ai/skills/markdown-standards/SKILL.md` and `.markdownlint-cli2.jsonc`.

Before a commit, render each changed diagram. Run markdownlint from the repository root.

```bash
docker run --rm -v "$PWD:/data" minlag/mermaid-cli:11.4.2 -i /data/docs/<page>.md -o /tmp/check.md
docker run --rm -v "$PWD:/w" -w /w davidanson/markdownlint-cli2:v0.17.2
```
