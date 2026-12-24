# Arbitaja documentation

Audience: everyone · Describes: this folder · Checked against code: 2026-12-14

These pages describe what Arbitaja does and how to use, run and connect to it. People read them, and so do the coding agents that work on this repository: the agent rules in `.ai/rules/` link here instead of repeating the same facts. Each fact is kept in one place.

How the code is built and how to change it is in [`AGENTS.md`](../AGENTS.md) and `.ai/rules/`. Planned work is in `.ai/specs/`. The reasons behind deliberate behaviour are in `.ai/decisions/`, and these pages link to them where it helps.

## Pages

| Page | For | Covers |
| :--- | :--- | :--- |
| [admin/running-a-competition.md](admin/running-a-competition.md) | admins | setting up a competition from start to finish; what the public sees and when; automatic checks; archiving and deleting |
| [admin/users-roles-permissions.md](admin/users-roles-permissions.md) | admins | signups, users, roles, and what each permission key allows |
| [admin/deleting-things.md](admin/deleting-things.md) | admins | which deletes are refused, the message for each, what to do instead; deleting scores and competitions |
| [judge/recording-points.md](judge/recording-points.md) | judges | how points get recorded, corrected and checked; the score history and Checks tabs |
| [app/add_history.md](app/add_history.md) | automation authors | recording points from curl, Ansible or scripts: `POST /api/v2/scoring/history` |
| [app/scoring-agents.md](app/scoring-agents.md) | agent authors, reviewers | the scoring agent API (`/api/v2/scoring/agent/…`): assignments, outcomes and their rules |
| [operations/configuration.md](operations/configuration.md) | operators | every `.env` and backend setting |
| [operations/deployment.md](operations/deployment.md) | operators | dev and prod profiles, routing, the SSL reverse proxy, health checks |
| [operations/maintenance.md](operations/maintenance.md) | operators | backups, upgrades, logs, the purge of deleted data, changing passwords and keys |
| [operations/scoring-agent.md](operations/scoring-agent.md) | operators | installing, configuring and running the scoring agent in the competition network |
| [security.md](security.md) | operators, reviewers | public paths, cookies, personal and agent API keys, scoring agents, CORS, what to change before going live |
| [troubleshooting.md](troubleshooting.md) | everyone | common errors and what they mean |
| [database/README.md](database/README.md) | developers | the database diagram (`database-erd.dbml`) and how it is kept up to date |
| [contributing.md](contributing.md) | developers | branches, commits, pull requests, tests |
| [release-notes.md](release-notes.md) | operators, automation authors, admins | what changes in each release, breaking changes first |

The API reference is generated from the code: Swagger UI is at `/swagger` and the OpenAPI JSON at `/api-docs` by default (dev profile only, see [operations/deployment.md](operations/deployment.md)).

## Writing a page

Every page starts with this header line:

```text
Audience: <who> · Describes: <source files or settings> · Checked against code: YYYY-MM-DD
```

- **Describes** names the code that the page documents. When that code changes, the page has to be checked again. It is also where to look when the page and the app disagree.
- **Checked against code** is the date someone last compared the page with the code.

The rules for a page:

- **Plain language first, exact names next to it.** Write "Deleting a school that still has people in it is refused (`409`)", so a person can follow the sentence and an agent can search for the name.
- **The code is the truth.** If a page and the app disagree, fix the page.
- **Pages state facts; they don't give agents instructions.** Instructions for agents belong in `.ai/rules/`.
- **Link reasons; don't copy them.** Where a page explains why, link to the decision record (`.ai/decisions/NNNN.*`).
- **No screenshots.** Nobody keeps screenshots up to date, and they can't be checked against the code.
- **Diagrams are Mermaid**, inside the page, so that both people and agents can read them as text. Follow `.ai/skills/mermaid-diagrams/SKILL.md`: a `---` title, emojis and `«stereotypes»` on nodes, light fills, top-to-bottom layout, and `classDef` styles at the end. Render a diagram before committing it:

  ```bash
  docker run --rm -v "$PWD:/data" minlag/mermaid-cli:11.4.2 -i /data/docs/<page>.md -o /tmp/check.md
  ```

- **Formatting** follows `.ai/skills/markdown-standards/SKILL.md`. Check it from the repository root (the settings are in `.markdownlint-cli2.jsonc`):

  ```bash
  docker run --rm -v "$PWD:/w" -w /w davidanson/markdownlint-cli2:v0.17.2
  ```

- **English.**
