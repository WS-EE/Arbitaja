---
paths:
  - "docs/**"
  - "app/**"
  - ".github/workflows/agent-release.yml"
  - ".github/dependabot.yml"
---

# Code and reference pages

Use the [page map](documentation.md#reference-pages) from code to pages and from pages to code. Find each affected topic in the [decision index](../decisions/README.md#index). Read all applicable accepted records and their partial replacements in full.

For wording alone, compare the original page with its source under **Describes**. Keep all conditions, limits, exceptions, examples, messages and step order.

Before a change to behavior, code or a technical fact, also read the rules for each affected area. Include their linked decisions. Follow dependencies across files, shared code and tests. For public contracts, check all clients. If scope is unclear, read all related rules.

| Area | Rules in `.ai/rules/` |
| :--- | :--- |
| All backend modules | `backend-hexagonal` plus each affected module below |
| Access, roles, keys, accounts | `backend-pam` |
| Sessions, authentication, public paths, backend configuration | `backend-common` |
| Competitions, links, archive, purge | `backend-competition` |
| Scores, checks, holds, agents | `backend-scoring` |
| Backend tests | `backend-testing` and all modules under test |
| Screens and frontend services | `frontend` plus applicable `frontend-routes`, `frontend-accounts` and `frontend-competition` |
| Go agent, agent API, release | `agent` |
| Compose, deployment, environment, dependencies | `deployment` |
| Liquibase, seeds, PostgreSQL | `database` |
| Queries and JPA | `database-model` |
| Schema, migrations, shared mappings | `database` and `database-model` |
