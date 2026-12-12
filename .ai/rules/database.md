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

The schema and seed data are managed by **Liquibase** 5 (pinned in `pom.xml` as `liquibase.version`; FSL-1.1-ALv2 licence, `decisions/0021.*`), which runs automatically when the backend starts. Spring Boot 4 runs it only because the pom has `spring-boot-starter-liquibase`; `liquibase-core` alone is not enough. The database is PostgreSQL 19; where its files live and how to move to a new major version is in `.ai/rules/deployment.md` and `docs/operations/maintenance.md`. Hibernate `ddl-auto` is `none`, so **entities never change the schema**. Every schema change needs a changeset.

```text
app/backend/src/main/resources/db.changelog/
  db.changelog-master.xml        includes the files below, in this order
  create/changelog.xml           schema: generated changesets (ids like 1773649464411-N, author "heinrich.vannas (generated)")
                                 plus hand-written ones (e.g. add-scoring-history-dashboard-index)
  data/seed-basic-data.xml       seed data: changesets seed-basic-NNN-<description>; sample data has context="dev,test"
  migration/0005-rbac-*.xml      spec 0005 (RBAC), one file per phase: schema and data migrations of tables the seed data writes
  migration/0018-production-defaults.xml   context production: turns off the sample accounts' login on old production databases
```

Rules:

- **Never edit a changeset that has already been applied.** Liquibase checksums them, and startup fails on databases that already ran it. Add a new changeset instead: append it to `create/changelog.xml` for schema changes of tables the seed data doesn't touch, or to `data/seed-basic-data.xml` for seed data, using the next `seed-basic-NNN` number.
- **A change to a table the seed data writes goes in a file under `migration/`, included after the seed data.** On a fresh database every file runs in master order, so a rename in `create/changelog.xml` would run before the seed changesets that still use the old names, and they would fail. Each migration starts with a `preConditions onFail="HALT"` check that stops with a readable message if existing data breaks the new constraints (duplicate names, `NULL`s).
- **Contexts:** `spring.liquibase.contexts` is `APP_ENVIRONMENT` (`production` by default, `dev`, `test`; `decisions/0019.*`). A changeset without a context runs everywhere: use that for anything production needs (permissions, roles, the admin, schema). Sample data gets `context="dev,test"`. Changing only a changeset's `context` attribute doesn't change its checksum. Never leave `contexts` empty: Liquibase then runs every changeset, sample accounts included.
- The admin and competitor user changesets substitute passwords, which changes their checksum, so they carry `<validCheckSum>ANY</validCheckSum>`: a changed `ADMIN_PASSWORD` after the first start is ignored instead of stopping the backend. Add the same to any new changeset that substitutes a setting.
- Seed passwords are hashed in SQL with `crypt('...', gen_salt('bf'))`, which needs the `pgcrypto` extension (`seed-basic-000`). Liquibase parameters `${adminUsername}`, `${adminPasswordPlain}`, `${competitorUsername}`, `${competitorPasswordPlain}` come from `application.yaml` and the env.
- After changing the schema, update the JPA entities in **every** module that maps the table (`*/adapter/out/persistence/entity/*JpaEntity`). Several tables, such as `school`, `personal_data`, `competition` and `competitor`, are mapped separately by more than one module.
- `docs/database/database-erd.dbml` is the ERD, kept by hand (`docs/database/README.md`). Update it in the same change as any schema changeset; it matched the changelog on 2026-12-07.
- `app/docker-build/arbitaja.sql` is the **old** init script. The postgres image (`docker-build/postgres.dockerfile`) no longer copies it, so it is not applied. Don't treat it as current; Liquibase is.
- To reset a dev DB: stop the stack and delete `app/database_data/`. Liquibase rebuilds and reseeds it on the next backend start.

## Seeded data (`seed-basic-data.xml`)

- Permissions: the seed changesets insert the old keys, and `migration/0005-rbac-1-core.xml` maps them to the current ones (one operation on one object type) and removes the keys that gated nothing. After the migrations the `permission` rows match `PermissionCode` exactly. The key → role table, and the old → new key map, are in `docs/admin/users-roles-permissions.md`; update it when a changeset changes grants.
- Roles `user`, `admin` and `scorer` (all `is_system`; `scorer` comes from `0005-rbac-3-api-keys.xml` and holds only `RECORD_SCORING_RESULTS`), plus `judge` and `organiser` (competition scope, not system roles, from `0005-rbac-4-scope.xml`), and the hierarchy from `0005-rbac-5-hierarchy.xml` (admin > organiser > judge > scorer and user; admin > user; `scorer` assignable anywhere). The permission checks follow it, so judge holds only `VIEW_UNPUBLISHED_RESULTS` and organiser only `MANAGE_COMPETITIONS` themselves. `admin` still holds every key directly (including `ASSIGN_ROLES` and `VIEW_AUDIT_LOG` from `0005-rbac-2-admin.xml` and `MANAGE_API_KEYS` from `0005-rbac-3-api-keys.xml`); `user` gets `VIEW_COMPETITIONS` and `VIEW_SCORING_RESULTS`.
- Users: the admin (`ADMIN_USERNAME`/`ADMIN_PASSWORD`, everywhere). Dev and test only: a competitor user (`COMPETITOR_USERNAME`/`COMPETITOR_PASSWORD`, default `competitor`/`123`), `noRolesTestUser`/`123` (no test uses it any more), the sample school `RandomSchool`, a competitor, the competition `Noor meister`, four criteria and scoring group structures. In production the admin's personal data has no school.

## Data model

- **Identity / PAM:**
  - `user` (username, bcrypt `salted_password`, `personal_data_id`, `login_enabled`: `false` blocks password login, for script accounts)
  - `api_key` (spec 0005 phase 3): personal API keys. `key_hash` (SHA-256 hex, unique), `key_prefix`, optional `competition_id`, `expires_at` (required, `CHECK expires_at > created_at`), `revoked_at`, `last_used_at`, `created_by_user_id` (nullable, cleared when that user is deleted). The old `api_token` table and `user.default_token_id` were dropped; `scoring_agent.token_id` and `agent_proxy.token_id` now point at `api_key`. `ApiKeyJpaEntity` reads the owner's and creator's usernames through the read-only `UsernameRefJpaEntity`: a `@Formula` can't name the `"user"` table, because Hibernate prefixes quoted identifiers in formulas with the entity alias.
  - `signup_user` (pending registrations that an admin approves into users)
  - `personal_data` (full_name, email, school_id; shared by users and competitors), `school`
  - RBAC (spec 0005): `role` (unique `name`, `description`, `is_system`, `assignable_scope`), `permission` (unique `key`, `operation` × `object_type` unique, `scopable`), `role_permission` (unique per role and permission), `user_role` (optional `competition_id` → competition: `NULL` is a global assignment; unique per user, role and competition with `NULLS NOT DISTINCT`), `role_hierarchy` (`senior_role_id` inherits `junior_role_id`; no self-links or duplicates; the `role_hierarchy_no_cycle` trigger from `0005-rbac-5-hierarchy.xml` refuses cycles and pairs already implied, so insert seeded pairs junior-first and never a pair the graph implies). `user_role.granted_by_user_id` → user records the grantor; deleting a user sets it to `NULL` on the assignments they granted (`UserRoleRepositoryPort.clearGrantor`). Three triggers from `0005-rbac-4-scope.xml` (`user_role_scope_check`, `role_permission_scope_check`, `role_scope_check`) refuse rows that break `role.assignable_scope`; the services check the same first, so a trigger error means a service check is missing.
  - `sod_constraint` (unique `name`, `kind` static/dynamic, `cardinality` ≥ 2) and `sod_constraint_role` (spec 0005 phase 6): separation-of-duties sets, read and written with native SQL in `SodConstraintPersistenceAdapter` (no JPA entities). None are seeded.
  - `audit_event` (spec 0005 phase 2): append-only trail of administrative functions. `actor_user_id`, `target_user_id`, `role_id`, `permission_id` and `competition_id` are plain ids **without** foreign keys, so the trail outlives deletes and never blocks one; `details` (jsonb) holds the names at the time.
- **Competitions:**
  - `competition` (name, start_time, end_time, `score_showtime`, `publish_scores`, `organizer_id` → user (a display and contact field: it grants nothing), `scoring_criteria_group_main_id` → scoring_groups_structure)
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
