# Maintenance

Audience: operators · Describes: `app/docker-compose.yaml` (`db` service, `database_data` and `agent-config` volumes), `db.changelog/**` (Liquibase), `common/config/SeedChangeLogCustomizer`, `application.yaml` (logging), `UserControllerV2` (password change), `PurgeDeletedDataService`, `DeletedDataPurgeJob` · Checked against code: 2026-12-24

Run commands from `app/`. The backend container is `backend` in production and `dev_backend` in development.

## Backups

The `postgresql` container stores PostgreSQL 19 files under `app/database_data/` in `database_data/19/docker`. For a backup while the stack runs, use `pg_dump`.

```bash
docker exec postgresql sh -c 'pg_dump -U postgres -d "$POSTGRES_DB" -Fc' > arbitaja-$(date +%F).dump
```

To restore data into an empty database, use this procedure.

1. Stop the backend with `docker compose --profile prod stop backend`.
2. Restore the dump.

   ```bash
   docker exec -i postgresql sh -c 'pg_restore -U postgres -d "$POSTGRES_DB" --clean --if-exists' < arbitaja-YYYY-MM-DD.dump
   ```

3. Start the backend.

You can also copy `app/database_data/` with PostgreSQL stopped. This requires the same major version (19).

**Database backups exclude the Server Built-in Agent's SSH keys and passwords** (spec 0042). Enter them again in the browser after restoration on a new server. You can also make a separate backup of `agent-config`. Protect this copy like the keys.

```bash
docker run --rm -v app_agent-config:/data:ro -v "$PWD:/backup" alpine tar czf /backup/agent-config-$(date +%F).tgz -C /data .
```

Examine the volume prefix with `docker volume ls`. It matches the Compose project (`app_` from `app/`). The backend replaces agent keys automatically.

## Upgrading

**Make a backup first.** For PostgreSQL 17, use the [migration procedure](#moving-from-postgresql-17-to-19) before these commands.

```bash
git pull
docker compose --profile prod build
docker compose --profile prod up -d
```

For the [Server Built-in Agent](deployment.md#server-built-in-agent), add `--profile agent` to the two `--profile prod` commands. Compose must recreate the container to apply the init setting.

- `git pull` updates version pins in `app/docker-build/` and `app/backend/pom.xml`. The build gets those versions. Occasionally use `--no-cache` to get newer base images with the same tag.
- Liquibase applies changes in sequence at startup. It stops at the first failure. Earlier changes can remain. Read the backend log before you try again.
- The upgrade disables password login for registered scoring agents. Each change produces a `USER_LOGIN_DISABLED` audit event. Personal keys on those accounts stop working. You can revoke them after the upgrade. Agent keys, scores and ordinary script account settings stay intact.
- Later changes to `ADMIN_USERNAME` have no effect on the administrator name or initial roles. Production disables sample account logins only on databases that received sample data. Disabled accounts stay disabled.

## Moving from PostgreSQL 17 to 19

Arbitaja used PostgreSQL 17 until December 2026. A new major version cannot read the previous data directory. PostgreSQL 18 and later use version directories (`database_data/19/docker` for 19) below `database_data/`.

Start this procedure **before** `git pull`, with the previous stack active.

1. Stop writes with `docker compose --profile prod stop backend`.
2. Dump all databases and roles.

   ```bash
   docker exec postgresql pg_dumpall -U postgres > arbitaja-pg17-$(date +%F).sql
   ```

3. Stop the stack. Keep the previous directory intact for rollback.

   ```bash
   docker compose --profile prod down
   sudo mv database_data database_data-pg17
   ```

4. Run `git pull`. Build the images. Start only the database. PostgreSQL 19 creates an empty database in a new `database_data/`.

   ```bash
   docker compose --profile prod build
   docker compose --profile prod up -d db
   ```

5. Restore the dump. Examine the row counts. Expect errors about the existing `postgres` role.

   ```bash
   docker exec -i postgresql psql -U postgres -d postgres < arbitaja-pg17-YYYY-MM-DD.sql
   docker exec postgresql sh -c 'psql -U postgres -d "$POSTGRES_DB" -c "select count(*) from competition"'
   ```

   `pg_dumpall` includes role passwords, so `POSTGRES_PASSWORD` in `.env` stays valid.

6. Start the other services with `docker compose --profile prod up -d`. Liquibase reports that the database is up to date.

For rollback, stop the stack. Rename `database_data-pg17` back to `database_data`. Check out the previous version (`postgres:17`). Delete `database_data-pg17` only after successful operation of the new version for some time.

## Logs

```bash
docker logs -f backend        # API: requests, errors, login attempts (usernames only)
docker logs -f frontend       # nginx access log
docker logs -f postgresql
```

For “An unexpected error occurred”, check the backend log for the cause and stack trace.

## The purge of deleted data

Until the purge, you can [restore deleted data](../admin/deleting-things.md) (spec 0024, `decisions/0027.*`).

- Restore scores from `scoring_history_deleted` on **Score history**.
- Restore a deleted competition with scores and all related data under **Admin → Competitions → All competitions → Deleted**.

At 03:30 server time (`app.deleted-data.purge-cron`), the backend permanently removes deleted data past the [retention period](configuration.md#optional-backend-settings) (`DELETED_DATA_RETENTION_DAYS`, default 90 days).

1. The backend locks each competition separately and checks its deletion date again. It skips restored competitions. A new deletion restarts the retention period.
2. Each purge removes the competition, scores, checks, scoring agents, agent accounts, keys and role assignments. Each transaction has a `DELETED_DATA_PURGED` audit entry with the competition name.
3. A final transaction removes unused competitors and criteria and expired deleted score rows. It has a separate audit entry.

A failure for one competition leaves it deleted but available for restoration. Other purges continue. The backend logs `Could not purge deleted competition <id>` at ERROR with the cause. It logs failures of the full run too. The backend tries again the next day.

A `pg_dump` before the purge retains deleted data. Restoration brings it back until the next applicable purge.

For earlier removal, decrease `DELETED_DATA_RETENTION_DAYS`. Restart the backend. The change applies at the next daily purge. There is no immediate purge button.

## Changing passwords and keys

| Credential | Procedure |
| :--- | :--- |
| User or administrator password | Use the profile page or **Admin → People → Users** with `MANAGE_USERS`. `ADMIN_PASSWORD` in `.env` applies only at first start. |
| [Personal API key](../app/add_history.md) | Check the [key lifetime](configuration.md#api-key-limits). Before expiry, create a replacement on your profile or the script account page under **Admin → People → Users**. Switch the script to it. Revoke the previous key. Revoke a leaked key immediately. **Admin → Access → API keys** lists all keys. |
| [Scoring agent key](scoring-agent.md) | Open **Admin → Competitions → All competitions → Edit → Agents → New key** (`MANAGE_SCORING_AGENTS`). Update the agent configuration. Restart the agent. First use disables the previous key. Default expiry is 7 days after competition end. The backend renews the Server Built-in Agent key. |
| `APP_REMEMBER_ME_KEY` | Set at least 32 random characters in `.env` (`openssl rand -base64 48`). Restart the backend. Existing “remember me” cookies expire. Users must log in again. |
| `POSTGRES_PASSWORD` | The database reads this only at creation. First change the database password (`docker exec -it postgresql psql -U postgres -c "ALTER USER postgres PASSWORD '...'"`). Update `.env`. Restart the backend. |

## Resetting a development database

**A reset deletes all data.** Stop the stack. Delete `app/database_data/`. At the next start, PostgreSQL creates an empty database. The backend restores the schema and seed data.
