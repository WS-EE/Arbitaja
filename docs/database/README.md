# Database diagram

Audience: developers · Describes: `app/backend/src/main/resources/db.changelog/create/changelog.xml`, `db.changelog/migration/*.xml` · Checked against code: 2026-12-24

`database-erd.dbml` describes every table, column and foreign key in [DBML](https://dbml.dbdiagram.io/docs/). To view it as a diagram, paste it into [dbdiagram.io](https://dbdiagram.io) or open it with any DBML viewer.

**Liquibase is the source of truth.** The schema is created and changed only by the Liquibase changelog (`app/backend/src/main/resources/db.changelog/`: `create/changelog.xml` and the files under `migration/`). The diagram is kept up to date **by hand** in the same change as every schema change. If the two disagree, the changelog is right.

The comparison on 2026-12-24 used PostgreSQL 19 after Liquibase initialization. The diagram matches all 34 application tables, 251 columns, 55 foreign keys and 61 unique indexes, including primary keys.

## Reading notes

- `user` is a reserved word in PostgreSQL. Quote it as `"user"` in SQL.
- Each school must have a name. The `created_at` column in `signup_user` stores a timestamp with a time zone.
- A dash (`-`) marks a one-to-one relationship. For example, each competition can have at most one row in `builtin_agent_competition`.
- **Every foreign key is `NO ACTION`.** A row can't be deleted while another row points at it. The app checks first and explains what blocks the delete; see [../admin/deleting-things.md](../admin/deleting-things.md).
- **`scoring_history` is append-only.** The latest row for a competitor and criterion that no other row replaces (`replaces_id`) is the current score. Deleted rows move to `scoring_history_deleted` until the purge ([../operations/maintenance.md](../operations/maintenance.md#the-purge-of-deleted-data)).
- **Some user and competition ids have no foreign key on purpose:** `audit_event`, the `*_by_user_id` columns of `competition`, `scoring_hold` and `scoring_history_deleted`, and the change batches. They record who did something and must never block deleting that user or competition.
- **Checks and scoring agents** (spec 0023): `scoring_host` (target hosts), `script`, `scoring_agent`, `scoring_check`, `scoring_check_run` and `scoring_hold`. Spec 0023 dropped the old plan's tables (`scoring_agent_transport`, `agent_proxy`, `scoring_groups_structure`, `scoring_logical_groups`, `logical_group_link`) and the template columns of `scoring_criteria` and `scoring_host`.
- **`criteria_dependency` isn't used.**
- **`role_hierarchy` (senior → junior) is followed by every permission check**; see [../admin/users-roles-permissions.md](../admin/users-roles-permissions.md#role-inheritance).
