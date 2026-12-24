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
  migration/0024-score-history-and-archiving.xml   spec 0024: six keys, the organiser change, corrections, the deleted-rows
                                 archive and change batches, archive and soft-delete marks on competitions
  migration/0023-scoring-agents.xml        spec 0023: drops the old plan's tables and columns, target hosts, scripts,
                                 agents, checks, runs, holds, agent keys, the three check and agent keys
                                 (included after 0024, which it builds on)
  migration/0030-agent-routing-and-competition-admin.xml   spec 0030: scoring_agent.is_default, scoring_check.agent_mode,
                                 the scopable ACCESS_COMPETITION_ADMIN key for admin and organiser
  migration/0035-score-output-and-reasons.xml   spec 0035: result_stderr, check_run_id, check_run_started_at, reason on
                                 scoring_history and scoring_history_deleted, reason on change batches; recovers the
                                 output of agent scores whose run is still the latest
  migration/0034-competitor-user-link.xml   spec 0034 (included after 0035): competitor.user_id, the kept_* columns on
                                 competitor_competition, the competitor_person and competition_competitor_person
                                 views; gives every competitor sharing a user's personal_data its own copy, then
                                 HALTs if any row is still shared
  migration/required-user-passwords.xml   user.salted_password and signup_user.salted_password NOT NULL; an old
                                 NULL becomes '!' (never matches) with login_enabled false
  migration/0042-built-in-agent.xml   spec 0042: scoring_agent.builtin, the five builtin_agent_* tables, the global
                                 MANAGE_BUILTIN_AGENT key for admin
  migration/0043-agent-login.xml      agent account login flags and audit entries (decision 0033)
```

Rules:

- **Never edit a changeset that has already been applied.** Liquibase checksums them, and startup fails on databases that already ran it. Add a new changeset instead: append it to `create/changelog.xml` for schema changes of tables the seed data doesn't touch, or to `data/seed-basic-data.xml` for seed data, using the next `seed-basic-NNN` number.
- **A change to a table the seed data writes goes in a file under `migration/`, included after the seed data.** On a fresh database every file runs in master order, so a rename in `create/changelog.xml` would run before the seed changesets that still use the old names, and they would fail. Each migration starts with a `preConditions onFail="HALT"` check that stops with a readable message if existing data breaks the new constraints (duplicate names, `NULL`s). Repair the data in the changeset instead only when the repair changes nothing users can do (as `required-user-passwords.xml` does for passwords nobody could log in with).
- **Contexts:** `spring.liquibase.contexts` is `APP_ENVIRONMENT` (`production` by default, `dev`, `test`; `decisions/0019.*`). A changeset without a context runs everywhere: use that for anything production needs (permissions, roles, the admin, schema). Sample data gets `context="dev,test"`. Changing only a changeset's `context` attribute doesn't change its checksum. Never leave `contexts` empty: Liquibase then runs every changeset, sample accounts included.
- The admin and competitor user changesets substitute passwords, which changes their checksum, so they carry `<validCheckSum>ANY</validCheckSum>`: a changed `ADMIN_PASSWORD` after the first start is ignored instead of stopping the backend. Add the same to any new changeset that substitutes a setting. For the existing seed files, `common/config/SeedChangeLogCustomizer` permits a different checksum only for the two other inserts that use `ADMIN_USERNAME` (013 and 019). It also requires evidence of the sample seed before migration 0018 can disable logins. Keep the original files and the stored checksums intact.
- Seed passwords are hashed in SQL with `crypt('...', gen_salt('bf'))`, which needs the `pgcrypto` extension (`seed-basic-000`). Liquibase parameters `${adminUsername}`, `${adminPasswordPlain}`, `${competitorUsername}`, `${competitorPasswordPlain}` come from `application.yaml` and the env.
- After changing the schema, update the JPA entities in **every** module that maps the table (`*/adapter/out/persistence/entity/*JpaEntity`). Several tables, such as `school`, `personal_data`, `competition` and `competitor`, are mapped separately by more than one module.
- `docs/database/database-erd.dbml` is the ERD, kept by hand (`docs/database/README.md`). Update it in the same change as any schema changeset; it matched the changelog on 2026-12-16.
- `app/docker-build/arbitaja.sql` is the **old** init script. The postgres image (`docker-build/postgres.dockerfile`) no longer copies it, so it is not applied. Don't treat it as current; Liquibase is.
- To reset a dev DB: stop the stack and delete `app/database_data/`. Liquibase rebuilds and reseeds it on the next backend start.

## Seeded data (`seed-basic-data.xml`)

- Permissions: the seed changesets insert the old keys, and `migration/0005-rbac-1-core.xml` maps them to the current ones (one operation on one object type) and removes the keys that gated nothing. After the migrations the `permission` rows match `PermissionCode` exactly. The key → role table, and the old → new key map, are in `docs/admin/users-roles-permissions.md`; update it when a changeset changes grants.
- Roles `user`, `admin` and `scorer` (all `is_system`; `scorer` comes from `0005-rbac-3-api-keys.xml` and holds only `RECORD_SCORING_RESULTS`), plus `judge` and `organiser` (competition scope, not system roles, from `0005-rbac-4-scope.xml`), and the hierarchy from `0005-rbac-5-hierarchy.xml` (admin > organiser > judge > scorer and user; admin > user; `scorer` assignable anywhere), changed by `0024-score-history-and-archiving.xml`: organiser no longer inherits judge but user, and holds its keys directly (`decisions/0023.*`). The permission checks follow it. Who holds which key now is in `docs/admin/users-roles-permissions.md`. `admin` still holds every key directly (including `ASSIGN_ROLES` and `VIEW_AUDIT_LOG` from `0005-rbac-2-admin.xml` and `MANAGE_API_KEYS` from `0005-rbac-3-api-keys.xml`); `user` gets `VIEW_COMPETITIONS` and `VIEW_SCORING_RESULTS`.
- Users: the admin (`ADMIN_USERNAME`/`ADMIN_PASSWORD`, everywhere). Dev and test only: a competitor user (`COMPETITOR_USERNAME`/`COMPETITOR_PASSWORD`, default `competitor`/`123`), `noRolesTestUser`/`123` (no test uses it any more), the sample school `RandomSchool`, a competitor, the competition `Noor meister` and four criteria (its sample scoring groups were removed by `0023-scoring-agents.xml`). In production the admin's personal data has no school.

## Data model

- **Identity / PAM:**
  - `user` (username, bcrypt `salted_password` (`NOT NULL`), `personal_data_id`, `login_enabled`: `false` blocks password login, for script accounts)
  - `api_key` (spec 0005 phase 3, `kind` from spec 0023): personal (`score`) and agent keys. `key_hash` (SHA-256 hex, unique), `key_prefix`, optional `competition_id`, `expires_at` (required, `CHECK expires_at > created_at`), `revoked_at`, `last_used_at`, `created_by_user_id` (nullable, cleared when that user is deleted). The old `api_token` table and `user.default_token_id` were dropped. `ApiKeyJpaEntity` reads the owner's and creator's usernames through the read-only `UsernameRefJpaEntity`: a `@Formula` can't name the `"user"` table, because Hibernate prefixes quoted identifiers in formulas with the entity alias.
  - `signup_user` (pending registrations that an admin approves into users)
  - `personal_data` (full_name, email, school_id; each user, signup and competitor has its own row, never shared since spec 0034), `school`
  - RBAC (spec 0005): `role` (unique `name`, `description`, `is_system`, `assignable_scope`), `permission` (unique `key`, `operation` × `object_type` unique, `scopable`), `role_permission` (unique per role and permission), `user_role` (optional `competition_id` → competition: `NULL` is a global assignment; unique per user, role and competition with `NULLS NOT DISTINCT`), `role_hierarchy` (`senior_role_id` inherits `junior_role_id`; no self-links or duplicates; the `role_hierarchy_no_cycle` trigger from `0005-rbac-5-hierarchy.xml` refuses cycles and pairs already implied, so insert seeded pairs junior-first and never a pair the graph implies). `user_role.granted_by_user_id` → user records the grantor; deleting a user sets it to `NULL` on the assignments they granted (`UserRoleRepositoryPort.clearGrantor`). Three triggers from `0005-rbac-4-scope.xml` (`user_role_scope_check`, `role_permission_scope_check`, `role_scope_check`) refuse rows that break `role.assignable_scope`; the services check the same first, so a trigger error means a service check is missing.
  - `sod_constraint` (unique `name`, `kind` static/dynamic, `cardinality` ≥ 2) and `sod_constraint_role` (spec 0005 phase 6): separation-of-duties sets, read and written with native SQL in `SodConstraintPersistenceAdapter` (no JPA entities). None are seeded.
  - `audit_event` (spec 0005 phase 2): append-only trail of administrative functions. `actor_user_id`, `target_user_id`, `role_id`, `permission_id` and `competition_id` are plain ids **without** foreign keys, so the trail outlives deletes and never blocks one; `details` (jsonb) holds the names at the time.
- **Competitions:**
  - `competition` (name, start_time, end_time, `score_showtime`, `publish_scores`, `organizer_id` → user (a display and contact field: it grants nothing), `archived_at`/`archived_by_user_id`, `deleted_at`/`deleted_by_user_id` (soft delete, spec 0024), `agent_scoring_closed_at`/`agent_scoring_closed_by_user_id` (spec 0023); the user ids have no foreign keys). Every lookup skips rows with `deleted_at`.
  - `competitor` (`public_display_name_type`: 1 full name / 2 school name / 3 alias; alias, personal_data_id (its own data), `user_id` (the linked user, spec 0034))
  - `competitor_competition` (join table, with the competitor's check `variables` in that competition, `jsonb`, `agent_id`, the competitor's own scoring agent for `competitor_default` checks, `null` for the default one, and `kept_full_name`, `kept_email`, `kept_school_id`, `kept_at`: the competitor's own data kept when it was linked to a user in a published competition)
  - Views (spec 0034, `decisions/0035.*`): `competitor_person` (a competitor's current data: the linked user's, else its own, with `display_name`) and `competition_competitor_person` (per membership, `membership_id` = `competitor_competition.id`: kept data, else the user's, else its own). **The display-name rule lives only in these views**; every query that shows a competitor's name in a competition reads `competition_competitor_person`, and lists outside a competition read `competitor_person`. Never compute it from `public_display_name_type` again.
- **Scoring:**
  - `scoring_criteria` (name, description, `total_points`, `is_manual`, `expected_result`, `visibility_level`). The template columns, `is_generalized` and `scoring_host_id` were dropped by spec 0023.
  - `competition_scoring_criteria` (criterion ↔ competition). Removing a criterion or competitor *from a competition* only deletes this link row (or the `competitor_competition` row), not the criterion or competitor itself.
  - `scoring_history` (competitor, competition, criterion, `points_given`, `result` (`TEXT`; an agent's cut standard output), `created_at`, `added_by_user_id`, `replaces_id` (unique, a correction's replaced row), `corrected_at`, `scoring_check_id`, `scoring_host_id`, and from spec 0035 `result_stderr`, `check_run_id`, `check_run_started_at` (the agent run the output came from, copied to a correction) and `reason`; the old `deleted_at` stays unused). It is append-only: the latest row per (competitor, criterion) that isn't replaced is the current score. It is indexed for the dashboard queries.
  - `scoring_history_deleted`: deleted score rows with every column plus `deleted_at`, `deleted_by_user_id`, `deletion_batch_id`, no foreign keys, until the purge (`decisions/0027.*`). `scoring_history_change_batch` and `scoring_history_change_batch_row` record each delete and restore, with its `reason`, for the Score changes view.
  - `criteria_dependency` (unused, kept)
- **Checks and agents (spec 0023):**
  - `scoring_host`: a target host (`competition_id`, unique `name`, `address` and `jump_address` with `{{placeholders}}`)
  - `script` (`competition_id`, unique `name`, `type` = the interpreter, `script` = the body (`TEXT`), `sha256`)
  - `scoring_agent` (`competition_id`, unique `name`, `user_id` → the agent's script account, `enabled`, `allowed_addresses`, `round_interval_seconds` ≥ 30, `concurrency` 1–64, `last_seen_at`, `agent_version`, `is_default` (spec 0030: at most one per competition, partial unique index `scoring_agent_one_default`))
  - `scoring_check` (one per competition and criterion: `agent_mode` (`competitor_default`, `competition_default`, `agent`; spec 0030, `decisions/0032.*`) and `agent_id` (set exactly when the mode is `agent`, `CHECK scoring_check_agent_mode_agent`), `script_id`, `target_host_id` (nullable; `CHECK scoring_check_ssh_has_target` requires it for `ssh`), `transport`, `match_rule`, `expected_output`, `timeout_seconds` 1–300, `args`)
  - `scoring_check_run`: only the latest run per check and competitor (`run_id` unique, `outcome`, `points`, `stdout`, `stderr`, times)
  - `scoring_hold` (at most one open hold per competitor and criterion, a partial unique index on `released_at IS NULL`)
  - `api_key.kind` (`score` or `agent`; an agent key must have a `competition_id`)
- **The Server Built-in Agent (spec 0042, `decisions/0037.*`, `0038.*`):**
  - `scoring_agent.builtin` (at most one per competition, partial unique index `scoring_agent_one_builtin`)
  - `builtin_agent_settings` (one row, `id = 1`: the server's `host_key_checking`), `builtin_agent_competition` (per competition: `use_server_logins`, set only by an admin; `host_key_checking`, null for the server's)
  - `builtin_agent_login` (the server's logins when `competition_id` is null, a competition's default when `target_host_id` is null, else a host's; `jump`; unique with `NULLS NOT DISTINCT`): `ssh_user`, `port`, and **only the generated file names** of the key and password (`key_file`, `password_file`), the key's fingerprint, and who set them when. **Never store an SSH key or password in the database**: they live only in files on the `agent-config` volume (`BuiltinAgentFilesPort`), so database backups and dumps never hold them.
  - `builtin_agent_host_key` (host keys entered by hand), `builtin_agent_forgotten_key` (learned keys to forget, until the agent reports the list applied)

## Query notes

- `user` is a reserved word in PostgreSQL, so write it as `"user"` in native SQL.
- Hex read paths prefer one query that returns a **record projection** (`scoring/adapter/out/persistence/projection/`) over loading entity graphs. Use the same approach for new dashboard or list queries.
- Paged list endpoints sort with `Pageable`. Make sure the sort property exists on the JPA entity the repository queries.
