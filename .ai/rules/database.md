---
paths:
  - "app/backend/src/main/resources/db.changelog/**"
  - "app/docker-build/arbitaja.sql"
  - "app/docker-build/postgres.dockerfile"
  - "docs/database/**"
  - "app/backend/src/main/java/**/persistence/**"
---

# Database (PostgreSQL + Liquibase)

## Source of truth: Liquibase

The schema and seed data are managed by **Liquibase**, which runs automatically when the backend starts. Hibernate `ddl-auto` is `none`, so **entities never change the schema**. Every schema change needs a changeset.

```text
app/backend/src/main/resources/db.changelog/
  db.changelog-master.xml        includes the two files below, in order
  create/changelog.xml           schema: generated changesets (ids like 1773649464411-N, author "heinrich.vannas (generated)")
                                 plus hand-written ones (e.g. add-scoring-history-dashboard-index)
  data/seed-basic-data.xml       seed data: changesets seed-basic-NNN-<description>, context="dev,test"
```

Rules:

- **Never edit a changeset that has already been applied.** Liquibase checksums them, and startup fails on databases that already ran it. Add a new changeset instead: append it to `create/changelog.xml` for schema changes, or to `data/seed-basic-data.xml` for seed data, using the next `seed-basic-NNN` number.
- No `spring.liquibase.contexts` is configured, so the `dev,test` context on the seed changesets does **not** restrict them. Seed data is applied in every environment, including prod.
- Seed passwords are hashed in SQL with `crypt('...', gen_salt('bf'))`, which needs the `pgcrypto` extension (`seed-basic-000`). Liquibase parameters `${adminUsername}`, `${adminPasswordPlain}`, `${competitorUsername}`, `${competitorPasswordPlain}` come from `application.yaml` and the env.
- After changing the schema, update the JPA entities in **every** module that maps the table (`*/adapter/out/persistence/entity/*JpaEntity`). Several tables, such as `school`, `personal_data`, `competition` and `competitor`, are mapped separately by more than one module.
- `docs/database/database-erd.dbml` is the ERD, kept by hand (`docs/database/README.md`). Update it in the same change as any schema changeset; it matched the changelog on 2026-12-06.
- `app/docker-build/arbitaja.sql` is the **old** init script. The postgres image (`docker-build/postgres.dockerfile`) no longer copies it, so it is not applied. Don't treat it as current; Liquibase is.
- To reset a dev DB: stop the stack and delete `app/database_data/`. Liquibase rebuilds and reseeds it on the next backend start.

## Seeded data (`seed-basic-data.xml`)

- Permissions (`key` uppercase, `name` lowercase for the old ones): `BASIC`, `ADMIN`, `VIEW_DASHBOARD`, `VIEW_USERS`, `EDIT_USERS`, `VIEW_SIGNUPS`, `ACCEPT_SIGNUPS`, `VIEW_ROLES`, `CREATE_UPDATE_ROLES`, `VIEW_PERMISSIONS`, `CREATE_UPDATE_PERMISSIONS`, `VIEW_COMPETITIONS`, `CREATE_UPDATE_COMPETITIONS`, `VIEW_COMPETITORS`, `CREATE_UPDATE_COMPETITORS`, `VIEW_SCHOOLS`, `CREATE_UPDATE_SCHOOLS`, `VIEW_SCORING_DASHBOARD`, `MANAGE_SCORING_CRITERIA`, `RECORD_SCORING_RESULTS`. These must match `PermissionCode`.
- Roles `user` and `admin`, with `role_relation` making admin the parent of user. The permission checks don't follow this inheritance. The `admin` role is granted the admin-level permissions explicitly. `user` gets `BASIC`, `VIEW_DASHBOARD`, `VIEW_COMPETITIONS` and `VIEW_SCORING_DASHBOARD`. The full key → role table is in `docs/admin/users-roles-permissions.md`; update it when a seed changeset changes grants.
- Users: the admin (`ADMIN_USERNAME`/`ADMIN_PASSWORD`), a competitor user (`COMPETITOR_USERNAME`/`COMPETITOR_PASSWORD`, default `competitor`/`123`), and `noRolesTestUser`/`123` for permission tests. There is also sample school `RandomSchool`, personal data, a competitor, and scoring group structures.

## Data model

- **Identity / PAM:**
  - `user` (username, bcrypt `salted_password`, `personal_data_id`, `default_token_id` → `api_token`; `api_token` is mapped by `ApiTokenJpaEntity` but not used by any endpoint)
  - `signup_user` (pending registrations that an admin approves into users)
  - `personal_data` (full_name, email, school_id; shared by users and competitors), `school`
  - `role`, `permission` (`key`, `name`, `key_object`), `role_permissions`, `user_role`, `role_relation` (parent_role_id → child_role_id)
- **Competitions:**
  - `competition` (name, start_time, end_time, `score_showtime`, `publish_scores`, `organizer_id` → user, `scoring_criteria_group_main_id` → scoring_groups_structure)
  - `competitor` (`public_display_name_type`: 1 full name / 2 school name / 3 alias; alias, personal_data_id)
  - `competitor_competition` (join table)
- **Scoring:**
  - `scoring_criteria` (name, description, `total_points`, `is_manual`, `is_generalized`, `expected_result`, `is_template`, `criteria_template_id` → self, `visibility_level`, `scoring_host_id`)
  - `competition_scoring_criteria` (criterion ↔ competition). Removing a criterion or competitor *from a competition* only deletes this link row (or the `competitor_competition` row), not the criterion or competitor itself.
  - `scoring_history` (competitor, competition, criterion, `points_given`, `result`, `created_at`, `deleted_at`, `added_by_user_id`). It is append-only: the latest row per (competitor, criterion) is the current score. It is indexed for the dashboard queries.
  - `criteria_dependency`, `scoring_logical_groups` + `logical_group_link`, `scoring_groups_structure` (tree via `scoring_parent_group_id`, `dynamic_variables` jsonb), `scoring_host`
- **Agents (planned, not used yet):** `scoring_agent`, `scoring_agent_transport`, `script`, `agent_proxy`. The tables exist in Liquibase, but no JPA entities map them yet.

## Query notes

- `user` is a reserved word in PostgreSQL, so write it as `"user"` in native SQL.
- Hex read paths prefer one query that returns a **record projection** (`scoring/adapter/out/persistence/projection/`) over loading entity graphs. Use the same approach for new dashboard or list queries.
- Paged list endpoints sort with `Pageable`. Make sure the sort property exists on the JPA entity the repository queries.
