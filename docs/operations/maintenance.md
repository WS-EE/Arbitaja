# Maintenance

Audience: operators · Describes: `app/docker-compose.yaml` (`db` service, `database_data` volume), `db.changelog/**` (Liquibase), `application.yaml` (logging), `UserControllerV2` (password change) · Checked against code: 2026-12-06

Commands run from `app/`. In development the backend container is `dev_backend` instead of `backend`.

## Backups

All data lives in PostgreSQL, in the `postgresql` container, stored in `app/database_data/`.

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

Copying `app/database_data/` while the database is stopped also works, but only with the same PostgreSQL major version (17).

## Upgrading

```bash
git pull
docker compose --profile prod build
docker compose --profile prod up -d
```

When the backend starts, **Liquibase** applies any new database changes automatically, and the changes can't be undone. **Take a backup before upgrading.** If the backend fails to start after an upgrade, read its log (below) before retrying. Liquibase stops at the first failing change and leaves the database as it was.

## Logs

```bash
docker logs -f backend        # API: requests, errors, login attempts (usernames only)
docker logs -f frontend       # nginx access log
docker logs -f postgresql
```

When the app shows "An unexpected error occurred", the backend log has the real cause and the stack trace.

## Changing passwords and keys

| What | How |
| :--- | :--- |
| A user's password, including the admin's | In the app: the user's profile page, or **Admin → Users** with `EDIT_USERS`. Changing `ADMIN_PASSWORD` in `.env` after the first start does nothing. |
| `API_KEY` | Edit `.env`, then run `docker compose --profile prod up -d backend`. Update every script that records scores at the same time; the old key stops working at once. |
| `APP_REMEMBER_ME_KEY` | Edit `.env` and restart the backend. Existing "remember me" cookies stop working, so users log in again. |
| `POSTGRES_PASSWORD` | The database sets it only on first creation. Change it inside the database first (`docker exec -it postgresql psql -U postgres -c "ALTER USER postgres PASSWORD '...'"`), then in `.env`, then restart the backend. |

## Resetting a development database

Stop the stack and delete `app/database_data/`. On the next start the database is created empty, and the backend rebuilds the schema and seed data. **This deletes all data.**
