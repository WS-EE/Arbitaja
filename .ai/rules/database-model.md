---
paths:
  - "app/backend/src/main/java/**/persistence/**"
  - "app/backend/src/main/resources/db.changelog/create/**"
  - "app/backend/src/main/resources/db.changelog/migration/**"
---

# Data model and queries

For schema, seed or shared mapping changes, read [the Liquibase rules](database.md). Check each module and [the ERD](../../docs/database/README.md).

## Query rules

- In native PostgreSQL queries, quote `user` as `"user"`.
- For new dashboards and lists, use one query with a record projection (`scoring/adapter/out/persistence/projection/`). Avoid entity graphs.
- Use `Pageable` for sort order on paged lists. Check that the repository's JPA entity has the sort property.

## Identity and access (PAM)

- `user` stores `username`, bcrypt `salted_password` (`NOT NULL`), `personal_data_id` and `login_enabled`. Set `login_enabled` to `false` to block password login for script accounts.
- `signup_user` holds pending registrations for admin approval. Each user, signup and competitor has a separate `personal_data` row (`full_name`, `email`, `school_id` for `school`). Do not share rows (spec 0034).
- `api_key` (spec 0005 phase 3) replaces `api_token` and `user.default_token_id`. Spec 0023 added `api_key.kind`. The `kind` determines if `competition_id` is optional (personal `score` key) or mandatory (`agent`).
- Keep `key_hash` unique (SHA-256 hex). Keep `key_prefix`, mandatory `expires_at` (`CHECK expires_at > created_at`), `revoked_at`, `last_used_at` and nullable `created_by_user_id`. Clear the creator ID on creator deletion.
- In `ApiKeyJpaEntity`, read the owner and creator usernames through read-only `UsernameRefJpaEntity`. Hibernate adds the entity alias to quoted identifiers in formulas. Thus `@Formula` cannot name `"user"`.

### Role-based access control (spec 0005)

| Table | Constraints and use |
| :--- | :--- |
| `role` | Unique `name`. Also `description`, `is_system` and `assignable_scope`. |
| `permission` | Unique `key`, unique pair of `operation` and `object_type`, and `scopable` |
| `role_permission` | Unique role and permission pair |
| `user_role` | Unique user, role and `competition_id` combination (`NULLS NOT DISTINCT`). `NULL` means global. |
| `role_hierarchy` | `senior_role_id` inherits `junior_role_id`. No self-links or duplicates. |
| `sod_constraint` and `sod_constraint_role` | Separation of duties (phase 6). Unique `name`, static or dynamic `kind`, `cardinality` ≥ 2. No initial sets or JPA entities. Use native SQL in `SodConstraintPersistenceAdapter` for reads and writes. |
| `audit_event` | Append-only admin audit trail (phase 2). `details` (jsonb) preserves names at the time of the event. |

- `user_role.granted_by_user_id` identifies the grantor. On user deletion, call `UserRoleRepositoryPort.clearGrantor` to set this field to `NULL` for each assignment that user granted.
- Insert junior pairs first. Do not insert implied pairs. The `role_hierarchy_no_cycle` trigger in `0005-rbac-5-hierarchy.xml` rejects cycles and implied pairs.
- Check `role.assignable_scope` in services before writes. A trigger error indicates a missing service check. The triggers in `0005-rbac-4-scope.xml` are `user_role_scope_check`, `role_permission_scope_check` and `role_scope_check`.
- Keep `actor_user_id`, `target_user_id`, `role_id`, `permission_id` and `competition_id` in `audit_event` without foreign keys. Audit records must survive deletions. They must not block them.

## Competitions

- `competition` stores `name`, `start_time`, `end_time`, `score_showtime` and `publish_scores`. `organizer_id` refers to a user for display and contact only. It grants no permissions.
- Spec 0024 added `archived_at`, `archived_by_user_id`, `deleted_at` and `deleted_by_user_id` for archives and soft deletion. Exclude rows with a non-null `deleted_at` from normal lookups. Spec 0023 added `agent_scoring_closed_at` and `agent_scoring_closed_by_user_id`. The three `*_by_user_id` fields have no foreign keys.
- `competitor` stores `alias`, its own `personal_data_id` and the linked `user_id` (spec 0034). `public_display_name_type` specifies full name (1), school (2) or alias (3).
- `competitor_competition` stores membership and check `variables` (`jsonb`). For `competitor_default` checks, `agent_id` selects the competitor's agent. A `null` value selects the competition default.
- In a competition with published scores, a link to a user preserves differing competitor data in the membership. Keep `kept_full_name`, `kept_email`, `kept_school_id` and `kept_at` (`decisions/0035.*`).

Use only the two views from spec 0034 for `display_name`. Do not calculate names from `public_display_name_type` in other queries.

| Query | View | Data in order of priority |
| :--- | :--- | :--- |
| Lists outside a competition | `competitor_person` | Linked user, then competitor |
| Names in a competition | `competition_competitor_person` (`membership_id` = `competitor_competition.id`) | Preserved membership data, linked user, then competitor |

## Scoring

- `scoring_criteria` stores `name`, `description`, `total_points`, `is_manual`, `expected_result` and `visibility_level`. Spec 0023 removed template columns, `is_generalized` and `scoring_host_id`. Keep the unused `criteria_dependency` table.
- To remove a criterion or competitor from a competition, delete only the link in `competition_scoring_criteria` or `competitor_competition`. Keep the criterion or competitor.
- `scoring_history` is append-only. For each competitor and criterion in the competition, use the latest score that no correction replaces. Keep the index for dashboard queries.
- Each score identifies the competitor, competition and criterion. Keep `points_given`, `created_at`, `added_by_user_id`, `scoring_check_id` and `scoring_host_id`. A correction stores `corrected_at` and a unique `replaces_id` for the previous row. Leave the old `deleted_at` unused.
- `result` (`TEXT`) holds the agent's truncated standard output. Spec 0035 added `result_stderr`, `check_run_id`, `check_run_started_at` and `reason`. For a correction, follow `replaces_id` to the nearest row with output. Keep the output and run details there.
- Until purge, `scoring_history_deleted` keeps all score data with `deleted_at`, `deleted_by_user_id` and `deletion_batch_id`, without foreign keys (`decisions/0027.*`).
- For **Score changes**, `scoring_history_change_batch` and `scoring_history_change_batch_row` record each deletion and restoration with its `reason`.

## Checks and agents (spec 0023)

`scoring_host`, `script` and `scoring_agent` each require a unique pair of `competition_id` and `name`.

- `scoring_host` holds the target `address` and `jump_address` with `{{placeholders}}`.
- `script` stores the interpreter in `type`, the body in `script` (`TEXT`) and the hash in `sha256`.
- `scoring_agent` stores the script account `user_id`, `enabled`, `allowed_addresses`, `round_interval_seconds` ≥ 30, `concurrency` from 1 to 64, `last_seen_at` and `agent_version`. The partial unique index `scoring_agent_one_default` permits at most one `is_default` agent for each competition (spec 0030).
- `scoring_check` permits one row for each competition and criterion pair. Keep `script_id`, `transport`, `match_rule`, `expected_output`, `timeout_seconds` from 1 to 300 and `args`. `target_host_id` can be null except for `ssh` (`CHECK scoring_check_ssh_has_target`).
- Set `agent_mode` to `competitor_default`, `competition_default` or `agent` (spec 0030, `decisions/0032.*`). Set `agent_id` if and only if the mode is `agent` (`CHECK scoring_check_agent_mode_agent`).
- `scoring_check_run` keeps only the latest run for each check and competitor. Keep `run_id` unique. Store `outcome`, `points`, `stdout`, `stderr` and times.
- `scoring_hold` permits at most one open hold for each competitor and criterion in a competition. Keep the partial unique index on `released_at IS NULL`.

### Server Built-in Agent

See spec 0042, `decisions/0037.*` and `0038.*`.

**Do not store private SSH keys or passwords in the database.** Keep these files only on `agent-config` through `BuiltinAgentFilesPort`. Database dumps and backups must exclude them.

- `scoring_agent.builtin` uses the partial unique index `scoring_agent_one_builtin` for at most one built-in agent for each competition.
- `builtin_agent_settings` stores server `host_key_checking` in one row (`id = 1`). `builtin_agent_competition` stores the competition setting. A null value selects the server setting. Only an admin can set `use_server_logins`.
- `builtin_agent_login` stores server logins for null `competition_id`. For a competition, a null `target_host_id` selects the default. A non-null value limits the login to one host. The IDs and `jump` form a unique combination with `NULLS NOT DISTINCT`.
- Keep `ssh_user` and `port`. For credentials, store only generated filenames (`key_file` and `password_file`), the key fingerprint and who set each secret and when.
- `builtin_agent_host_key` stores manual host key entries. `builtin_agent_forgotten_key` lists learned keys to remove until the agent confirms removal.
