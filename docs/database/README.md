# Database diagram

Audience: developers · Describes: `app/backend/src/main/resources/db.changelog/create/changelog.xml`, `db.changelog/migration/*.xml` · Checked against code: 2026-12-24

Open [`database-erd.dbml`](database-erd.dbml) in a [DBML](https://dbml.dbdiagram.io/docs/) viewer or paste it into [dbdiagram.io](https://dbdiagram.io). It shows each table, column and foreign key.

Only Liquibase changes the schema. Follow the changelog in `app/backend/src/main/resources/db.changelog/` (`create/changelog.xml` and `migration/`) if the diagram differs. Update the diagram manually with each schema change.

On 2026-12-24, the diagram matched PostgreSQL 19 after Liquibase initialization. The comparison covered 34 application tables, 251 columns, 55 foreign keys and 61 unique indexes including primary keys.

## Reading notes

- Quote the reserved word `user` as `"user"` in PostgreSQL.
- Each school must have a name. The `created_at` timestamp in `signup_user` includes the time zone.
- A dash (`-`) indicates one-to-one. Each competition has at most one `builtin_agent_competition` row.
- All foreign keys use `NO ACTION`. References prevent deletion. Arbitaja first [identifies the cause](../admin/deleting-things.md).
- `scoring_history` is append-only. The latest unreplaced row (`replaces_id`) for each competitor and criterion gives the current score. Deleted rows stay in `scoring_history_deleted` until the [purge](../operations/maintenance.md#the-purge-of-deleted-data).
- Some user and competition IDs have no foreign keys. They preserve history without preventing deletion. These include `audit_event`, `*_by_user_id` in `competition`, `scoring_hold`, `scoring_history_deleted` and change batches.
- Spec 0023 added `scoring_host` (targets), `script`, `scoring_agent`, `scoring_check`, `scoring_check_run` and `scoring_hold`. It removed `scoring_agent_transport`, `agent_proxy`, `scoring_groups_structure`, `scoring_logical_groups`, `logical_group_link` and template columns in `scoring_criteria` and `scoring_host`.
- The app does not use `criteria_dependency`.
- All permission checks follow [`role_hierarchy`](../admin/users-roles-permissions.md#role-inheritance) (senior → junior).
