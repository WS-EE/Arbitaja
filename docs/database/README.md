# Database diagram

Audience: developers · Describes: `app/backend/src/main/resources/db.changelog/create/changelog.xml` · Checked against code: 2026-12-06

`database-erd.dbml` describes every table, column and foreign key in [DBML](https://dbml.dbdiagram.io/docs/). To view it as a diagram, paste it into [dbdiagram.io](https://dbdiagram.io) or open it with any DBML viewer.

**Liquibase is the source of truth.** The schema is created and changed only by the Liquibase changelog (`app/backend/src/main/resources/db.changelog/create/changelog.xml`). The diagram is kept up to date **by hand** in the same change as every schema change. If the two disagree, the changelog is right.

Last full comparison: 2026-12-06. All tables, columns and foreign keys match the changelog.

## Reading notes

- `user` is a reserved word in PostgreSQL. Quote it as `"user"` in SQL.
- **Every foreign key is `NO ACTION`.** A row can't be deleted while another row points at it. The app checks first and explains what blocks the delete; see [../admin/deleting-things.md](../admin/deleting-things.md).
- **`scoring_history` is append-only.** The latest row for a competitor and criterion is the current score.
- **Tables defined but not used yet:** `scoring_agent`, `scoring_agent_transport`, `script` and `agent_proxy`, which are planned for scoring agents. No code maps them yet.
- **`role_relation` (parent → child) isn't used for permission checks**; see [../admin/users-roles-permissions.md](../admin/users-roles-permissions.md).
