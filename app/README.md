# Install Arbitaja

The full guides are in [`docs/operations/`](../docs/operations/):

- [configuration.md](../docs/operations/configuration.md): every `.env` setting, and what to change for production
- [deployment.md](../docs/operations/deployment.md): the dev and prod profiles, routing, the SSL reverse proxy and its firewall rules
- [maintenance.md](../docs/operations/maintenance.md): backups, upgrades, logs, changing passwords and keys

Before going live, read [docs/security.md](../docs/security.md).

## Quick start

```bash
cd app
cp .env-example .env        # then edit .env; see configuration.md
docker compose --profile dev build && docker compose --profile dev up -d     # development: http://localhost:3000/
docker compose --profile prod build && docker compose --profile prod up -d   # production: port 8080, put an SSL proxy in front
```

On Linux, prefix the commands with `sudo` if your user isn't in the `docker` group.
