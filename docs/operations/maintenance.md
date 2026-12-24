# Maintenance

Audience: operators · Describes: `app/docker-compose.yaml` (`db` service, `database_data` and `agent-config` volumes), `db.changelog/**` (Liquibase), `common/config/SeedChangeLogCustomizer`, `application.yaml` (logging), `UserControllerV2` (password change), `PurgeDeletedDataService`, `DeletedDataPurgeJob` · Checked against code: 2026-12-24

Commands run from `app/`. In development the backend container is `dev_backend` instead of `backend`.

## Backups

All data lives in PostgreSQL 19, in the `postgresql` container, stored in `app/database_data/` (the database files are in `database_data/19/docker`).

Back up with `pg_dump` while the stack runs:

```bash
docker exec postgresql sh -c 'pg_dump -U postgres -d "$POSTGRES_DB" -Fc' > arbitaja-$(date +%F).dump
```

To restore into an empty database:

1. Stop the backend: `docker compose --profile prod stop backend`.
2. Restore:

   ```bash
   docker exec -i postgresql sh -c 'pg_restore -U postgres -d "$POSTGRES_DB" --clean --if-exists' < arbitaja-YYYY-MM-DD.dump
   ```

3. Start the backend again.

Copying `app/database_data/` while the database is stopped also works, but only with the same PostgreSQL major version (19).

**The Server Built-in Agent's SSH keys and passwords aren't in the database** (spec 0042), so a database backup doesn't hold them: after restoring onto a new server, enter them again in the browser, or back up the `agent-config` volume as well, which holds them (keep that copy as safe as the keys themselves):

```bash
docker run --rm -v app_agent-config:/data:ro -v "$PWD:/backup" alpine tar czf /backup/agent-config-$(date +%F).tgz -C /data .
```

The volume's name starts with the Compose project name (`app_` when run from `app/`; `docker volume ls` shows it). The agent keys need no backup: the backend makes new ones.

## Upgrading

The upgrade disables password login for registered scoring agents. It records each change as `USER_LOGIN_DISABLED` in the audit log. Personal keys on these accounts stop working. You can still revoke them. Agent keys and existing scores stay intact. Ordinary script accounts keep their settings.

```bash
git pull
docker compose --profile prod build
docker compose --profile prod up -d
```

If you use the [Server Built-in Agent](deployment.md#server-built-in-agent), include `--profile agent` with `--profile prod` in both commands. Compose must recreate the agent container to apply the new init setting.

Image versions are pinned in `app/docker-build/` and `app/backend/pom.xml`, so `git pull` brings updated versions; the build fetches them. Build with `--no-cache` now and then to pick up a newer base image under the same tag.

**Take a backup before the upgrade.** At startup, Liquibase applies the new database changes in sequence. It stops at the first failure. Earlier changes can remain in the database. Read the backend log before you try again.

A change to `ADMIN_USERNAME` after installation does not rename the administrator or change the initial role assignments. The production update for sample accounts runs only if the database received sample data. It disables password login for the sample accounts. The upgrade keeps accounts that were already disabled in that state.

## Moving from PostgreSQL 17 to 19

Arbitaja used PostgreSQL 17 until December 2026. A new major version can't read the old data folder, and PostgreSQL 18+ images also keep the data in a different place (`database_data/19/docker` instead of the top of `database_data/`). Move the data with a dump and restore **before** starting the upgraded stack. Run this while the old version (before `git pull`) is still running:

1. Stop the backend, so nothing writes: `docker compose --profile prod stop backend`.
2. Dump everything, roles included:

   ```bash
   docker exec postgresql pg_dumpall -U postgres > arbitaja-pg17-$(date +%F).sql
   ```

3. Stop the stack and keep the old data folder aside, unchanged, for a rollback:

   ```bash
   docker compose --profile prod down
   sudo mv database_data database_data-pg17
   ```

4. `git pull`, then build and start only the database, which creates an empty PostgreSQL 19 in a new `database_data/`:

   ```bash
   docker compose --profile prod build
   docker compose --profile prod up -d db
   ```

5. Restore the dump (errors about the `postgres` role already existing are expected) and check the row counts:

   ```bash
   docker exec -i postgresql psql -U postgres -d postgres < arbitaja-pg17-YYYY-MM-DD.sql
   docker exec postgresql sh -c 'psql -U postgres -d "$POSTGRES_DB" -c "select count(*) from competition"'
   ```

   `pg_dumpall` also restores the role passwords, so the `POSTGRES_PASSWORD` in `.env` keeps working.

6. Start the rest: `docker compose --profile prod up -d`. Liquibase reports that the database is up to date.

To roll back, stop the stack, put `database_data-pg17` back as `database_data`, and check out the previous version (it uses the `postgres:17` image). Delete `database_data-pg17` once the new version has run for a while.

## Logs

```bash
docker logs -f backend        # API: requests, errors, login attempts (usernames only)
docker logs -f frontend       # nginx access log
docker logs -f postgresql
```

When the app shows "An unexpected error occurred", the backend log has the real cause and the stack trace.

## The purge of deleted data

Deleting a competition that has scores, or deleting scores, doesn't remove them at once (spec 0024, `decisions/0027.*`). Deleted score rows wait in `scoring_history_deleted` and can be restored on the competition's **Score history** tab; a deleted competition waits under **Admin → Competitions → All competitions → Deleted** with everything it had. Rules and permissions are in [../admin/deleting-things.md](../admin/deleting-things.md).

Once a day (03:30 server time, `app.deleted-data.purge-cron`) the backend removes for good what was deleted more than `DELETED_DATA_RETENTION_DAYS` days ago (default 90, [configuration.md](configuration.md#optional-backend-settings)): the deleted score rows, and each deleted competition with its scores, checks, scoring agents and their accounts and keys, role assignments, and the competitors and criteria no other competition uses. Each competition is purged on its own, with its own audit log entry (`DELETED_DATA_PURGED`, naming it); then the unused competitors and criteria and the old deleted score rows go, with one more entry. A competition that can't be purged is logged at ERROR (`Could not purge deleted competition <id>`, with the cause) and changes nothing: it stays deleted and restorable, the others are purged, and the next day's run tries it again. A run that fails as a whole is logged and tried again the next day.

- **Restoring during a purge.** Before removing a competition, the server locks it and checks its deletion date again. If you have already restored it, the purge skips it. If you deleted it again, the retention period starts from the new deletion.
- **Backups keep deleted data.** A `pg_dump` taken before the purge still holds it; restoring that dump brings it back, and the next purge removes it again if it is still old enough.
- **To remove something sooner**, lower `DELETED_DATA_RETENTION_DAYS` and restart the backend; the next daily run uses the new value. There is no button to purge at once.

## Changing passwords and keys

| What | How |
| :--- | :--- |
| A user's password, including the admin's | In the app: the user's profile page, or **Admin → People → Users** with `MANAGE_USERS`. Changing `ADMIN_PASSWORD` in `.env` after the first start does nothing. |
| A personal API key | Keys expire (90 days by default). To rotate one without downtime, create a new key on the profile (or, for a script account, on its page under **Admin → People → Users**), switch the script to it, then revoke the old key. Revoke a leaked key at once; **Admin → Access → API keys** lists every key. See [../app/add_history.md](../app/add_history.md). |
| A scoring agent's key | On the competition admin page (**Edit** in **Admin → Competitions → All competitions**) → **Agents** → **New key** (`MANAGE_SCORING_AGENTS`). Put the new key into the agent's configuration and restart it; the old key stops working the first time the new one is used. Agent keys expire 7 days after the competition's end time. See [scoring-agent.md](scoring-agent.md). The Server Built-in Agent's key is renewed by the backend itself. |
| `APP_REMEMBER_ME_KEY` | Edit `.env` (at least 32 random characters, `openssl rand -base64 48`) and restart the backend. Existing "remember me" cookies stop working, so users log in again. |
| `POSTGRES_PASSWORD` | The database sets it only on first creation. Change it inside the database first (`docker exec -it postgresql psql -U postgres -c "ALTER USER postgres PASSWORD '...'"`), then in `.env`, then restart the backend. |

## Resetting a development database

Stop the stack and delete `app/database_data/`. On the next start the database is created empty, and the backend rebuilds the schema and seed data. **This deletes all data.**
