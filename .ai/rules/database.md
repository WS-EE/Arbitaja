---
paths:
  - "app/backend/src/main/resources/db.changelog/**"
  - "app/backend/src/main/java/com/arbitaja/backend/common/config/SeedChangeLogCustomizer.java"
  - "app/backend/src/main/java/com/arbitaja/backend/common/config/AdminSeedPasswordCheck.java"
  - "app/docker-build/arbitaja.sql"
  - "app/docker-build/postgres.dockerfile"
---

# PostgreSQL and Liquibase

Liquibase 5 creates the schema and seed data at startup. `pom.xml` fixes `liquibase.version` (FSL-1.1-ALv2 license, `decisions/0021.*`). Spring Boot 4 needs `spring-boot-starter-liquibase`. `liquibase-core` alone cannot start migrations. Hibernate `ddl-auto` is `none`. Entities do not change the schema.

For PostgreSQL 19 storage and major upgrades, see [`.ai/rules/deployment.md`](deployment.md) and [`docs/operations/maintenance.md`](../../docs/operations/maintenance.md). The image in `docker-build/postgres.dockerfile` no longer copies `app/docker-build/arbitaja.sql`. Ignore this obsolete script.

## Schema and seed changes

1. For schema or shared mapping changes, read [the model rules](database-model.md).
2. **Do not edit applied changesets.** A checksum mismatch stops startup. Add a new changeset for each change.

   | Change | Where to add it |
   | :--- | :--- |
   | Schema without seed writes | Append to `create/changelog.xml`. |
   | Seed data | Append to `data/seed-basic-data.xml` with the next `seed-basic-NNN` number. |
   | Schema with seed writes | Add a file under `migration/`. Include it after the seed data in `db.changelog-master.xml`. |

   On a new database, an early rename in `create/changelog.xml` breaks seeds that use the previous name.

3. Start each migration with `preConditions onFail="HALT"`. If data violates new constraints (duplicate names, `NULL` values), stop with a clear message. Repair data in the changeset only if the repair cannot change user capabilities. For example, `required-user-passwords.xml` replaces unusable passwords.
4. For a schema change, update `*/adapter/out/persistence/entity/*JpaEntity` in **each** module that maps the table. Multiple modules map `school`, `personal_data`, `competition` and `competitor`.
5. For schema changes, update the ERD [`docs/database/database-erd.dbml`](../../docs/database/database-erd.dbml) manually in the same change. See [`docs/database/README.md`](../../docs/database/README.md). The diagram matched the changelog on 2026-12-16.

## Changelog sequence

`db.changelog-master.xml` includes these files in order from `app/backend/src/main/resources/db.changelog/`. 0023 depends on 0024. 0034 follows 0035.

| File | Changes |
| :--- | :--- |
| `create/changelog.xml` | Generated schema (IDs `1773649464411-N`, author "heinrich.vannas (generated)") and manual changesets such as `add-scoring-history-dashboard-index` |
| `data/seed-basic-data.xml` | `seed-basic-NNN-<description>` changesets |
| `migration/0005-rbac-*.xml` | Spec 0005 RBAC schema and seed migrations, one file for each phase |
| `migration/0018-production-defaults.xml` | Disable sample logins on existing `production` databases with the sample seed |
| `migration/0024-score-history-and-archiving.xml` | Six keys, organizer change, corrections, deleted score archive, batches, competition archive and soft deletion marks |
| `migration/0023-scoring-agents.xml` | Remove obsolete tables and columns. Add target hosts, scripts, agents, checks, runs, holds, agent keys and three agent and check permissions. |
| `migration/0030-agent-routing-and-competition-admin.xml` | `scoring_agent.is_default`, `scoring_check.agent_mode` and scopable `ACCESS_COMPETITION_ADMIN` for `admin` and `organiser` |
| `migration/0035-score-output-and-reasons.xml` | Add `result_stderr`, `check_run_id`, `check_run_started_at` and `reason` to `scoring_history` and `scoring_history_deleted`. Add `reason` to change batches. Recover output only if the agent run remains the latest. |
| `migration/0034-competitor-user-link.xml` | Add `competitor.user_id`, `competitor_competition` columns `kept_*` and views `competitor_person` and `competition_competitor_person`. Copy shared `personal_data` for each competitor. After the copy, stop if a competitor and user share a row. |
| `migration/required-user-passwords.xml` | Set `user.salted_password` and `signup_user.salted_password` to `NOT NULL`. Replace `NULL` with `'!'` (cannot match). For affected users, set `login_enabled` to `false`. |
| `migration/0042-built-in-agent.xml` | `scoring_agent.builtin`, five `builtin_agent_*` tables and global `MANAGE_BUILTIN_AGENT` for `admin` |
| `migration/0043-agent-login.xml` | Disable agent password login. Record audit entries (decision 0033). |

## Context and checksums

- Set `spring.liquibase.contexts` to `APP_ENVIRONMENT` (`production` by default, `dev` or `test`, `decisions/0019.*`). An empty `contexts` runs **all** changesets. This includes sample accounts.
- Omit the context for schema, permissions, roles, admin and other data necessary in production. These changesets run everywhere. Use `context="dev,test"` for samples. A change to `context` alone preserves the checksum.
- Password substitution changes the admin and competitor seed checksums. `<validCheckSum>ANY</validCheckSum>` prevents startup failure after `ADMIN_PASSWORD` changes. Later changes do not reset the password. Add the same element to each new changeset that substitutes a setting.
- Keep existing files and stored checksums intact. `common/config/SeedChangeLogCustomizer` permits checksum differences only for the two other `ADMIN_USERNAME` inserts (013 and 019). It examines the sample seed before migration 0018 can disable logins.
- Use `crypt('...', gen_salt('bf'))` in SQL to hash seed passwords. This needs `pgcrypto` (`seed-basic-000`). `application.yaml` supplies `${adminUsername}`, `${adminPasswordPlain}`, `${competitorUsername}` and `${competitorPasswordPlain}` from the environment.

## Seeded data (`seed-basic-data.xml`)

- `migration/0005-rbac-1-core.xml` converts old permission keys to operation and object type pairs. It removes unused keys. After migration, `permission` must match `PermissionCode` exactly. For grant changes, update the permission tables and key map in [`docs/admin/users-roles-permissions.md`](../../docs/admin/users-roles-permissions.md#permission-keys).
- `user`, `admin` and `scorer` have `is_system`. `user` gets `VIEW_COMPETITIONS` and `VIEW_SCORING_RESULTS`. `0005-rbac-3-api-keys.xml` adds `scorer` with only `RECORD_SCORING_RESULTS`.
- `admin` holds all keys directly. These include `ASSIGN_ROLES` and `VIEW_AUDIT_LOG` from `0005-rbac-2-admin.xml` and `MANAGE_API_KEYS` from `0005-rbac-3-api-keys.xml`.
- `0005-rbac-4-scope.xml` adds ordinary competition roles `judge` and `organiser`. `0005-rbac-5-hierarchy.xml` permits `scorer` assignments in all scopes. It adds `admin > organiser > judge` and gives `judge` the junior roles `scorer` and `user`. `admin > user` stays.
- `0024-score-history-and-archiving.xml` replaces `organiser > judge` with `organiser > user`. The organizer holds keys directly (`decisions/0023.*`). Permission checks follow the changed hierarchy.
- All environments create an admin (`ADMIN_USERNAME`/`ADMIN_PASSWORD`). In production the admin has no school.
- Development and test seeds also add `COMPETITOR_USERNAME`/`COMPETITOR_PASSWORD` (default `competitor`/`123`) and `noRolesTestUser`/`123` (unused by tests). They add school `RandomSchool`, a competitor, competition `Noor meister` and four criteria. `0023-scoring-agents.xml` removed sample scoring groups.

**A [development reset](../../docs/operations/maintenance.md#resetting-a-development-database) deletes all data.** Stop the stack. Delete `app/database_data/`. Liquibase restores the schema and seeds at next backend startup.
