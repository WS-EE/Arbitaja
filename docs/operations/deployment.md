# Deployment

Audience: operators · Describes: `app/docker-compose.yaml`, `app/docker-build/**` (Dockerfiles, `19-backend.envsh`, `dev/nginx.conf`, `prod/nginx.conf`), `common/web/HealthController`, `app/agent/Dockerfile` · Checked against code: 2026-12-24

Arbitaja runs with Docker Compose. Everything is defined in `app/docker-compose.yaml` and selected with a **profile**: `dev` or `prod`. Run every command from the `app/` folder, after creating `app/.env` ([configuration.md](configuration.md)). On Linux, prefix the commands with `sudo` if your user isn't in the `docker` group.

## Production

```bash
cd app
docker compose --profile prod build
docker compose --profile prod up -d
```

This serves the whole site on **port 8080**. It is meant to sit behind an SSL reverse proxy (see below).

A **scoring agent** (`app/agent/`, spec 0023) usually runs inside the competition network, not next to Arbitaja, and only calls out to Arbitaja's address over HTTPS. Build and run it as described in [scoring-agent.md](scoring-agent.md). The [Server Built-in Agent](#server-built-in-agent) is the exception. The reverse proxy must pass `/api/v2/scoring/agent/…` like any other API path; the address an agent's allowed addresses are checked against is the one this proxy reports in `X-Forwarded-For` ([../app/scoring-agents.md](../app/scoring-agents.md)).

```mermaid
---
title: Arbitaja production deployment (prod profile)
---
graph TB
    subgraph Clients["📱 Clients"]
        direction TB
        Browser["📱 «web»<br/>Browser"]
        Scripts["🤖 «service»<br/>Scoring scripts<br/>curl / Ansible + X-API-KEY"]
    end

    subgraph Host["🖥️ Docker host"]
        direction TB
        SSLProxy["⚖️ «load balancer»<br/>Host nginx, SSL<br/>Port 443"]
        subgraph Compose["🏗️ prod containers"]
            direction TB
            Frontend["🔗 «web»<br/>frontend: nginx + built Vue app<br/>Port 8080"]
            Backend["🏗️ «api»<br/>backend: Spring Boot<br/>Port 8080 (internal)"]
            Database["🗄️ «database server»<br/>postgresql: PostgreSQL 19<br/>Port 5432 (internal)"]
            DataDir["💾 app/database_data/"]
        end
    end

    %% Primary data flow
    Browser -->|"«uses» HTTPS"| SSLProxy
    Scripts -->|"«uses» POST /api/v2/scoring/history"| SSLProxy
    SSLProxy -->|"«uses» HTTP"| Frontend
    Frontend -->|"«uses» /api/* with prefix removed"| Backend
    Backend -->|"«uses» JDBC"| Database
    %% Storage
    Database -.->|"«deployed on»"| DataDir

    classDef app fill:#f8f9fa,stroke:#495057,stroke-width:2px
    classDef proxy fill:#f8f9fa,stroke:#20a39e,stroke-width:3px
    classDef api fill:#f8f9fa,stroke:#01579b,stroke-width:3px
    classDef db fill:#f8f9fa,stroke:#c92a2a,stroke-width:3px
    classDef tool fill:#f8f9fa,stroke:#ffcc02,stroke-width:2px
    classDef store fill:#f8f9fa,stroke:#c92a2a,stroke-width:1px
    classDef group fill:none,stroke:#01579b,stroke-width:1px

    class Browser app
    class Scripts tool
    class SSLProxy,Frontend proxy
    class Backend api
    class Database db
    class DataDir store
    class Clients,Host,Compose group
```

| Container | What it is |
| :--- | :--- |
| `frontend` | nginx serving the built web app. It also forwards `/api/` to the backend. Port 8080. |
| `backend` | the Spring Boot API, built from `app/backend` |
| `postgresql` | PostgreSQL 19. Data is stored in `app/database_data/` (the files themselves in `database_data/19/docker`). |

Swagger UI and the OpenAPI JSON are **not** served in production: the backend turns them off unless `API_DOCS_ENABLED=true` (only the dev profile sets it), and the prod nginx answers `/api/swagger`, `/api/swagger-ui/…` and `/api/api-docs` with 404. It also blocks the configured schema and its subpaths under `/api`.

The prod nginx also:

- adds `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff` and `Referrer-Policy: same-origin` to every response, and a `Content-Security-Policy` header that allows only the app's own scripts, styles, images, fonts and API calls (plus inline styles, which ECharts needs). A change that loads anything from another site, or embeds a frame, has to widen the policy in `docker-build/prod/nginx.conf`, or the browser blocks it.
- passes the client's address (`X-Real-IP`, `X-Forwarded-For`) and the outer proxy's `X-Forwarded-Proto` to the backend. The backend reads `X-Forwarded-For` from the right and trusts only proxies with private addresses, so the outer proxy must append to the header (`$proxy_add_x_forwarded_for`, as below), and the client can't choose its own address. The login limit depends on it ([../security.md](../security.md#logins-and-cookies)).

The backend starts in production mode and refuses the example `.env` until `ADMIN_PASSWORD` and `APP_REMEMBER_ME_KEY` are changed ([configuration.md](configuration.md)).

The stack starts in order: the database, then the backend once PostgreSQL accepts connections, then the frontend once the backend answers `/health`. `docker compose ps` shows each service's health. The backend runs as the unprivileged user `arbitaja` (uid 10001) and writes nothing outside `/tmp`; its logs go to standard output.

### Server Built-in Agent

The profile `agent` adds the Server Built-in Agent (spec 0042), with either stack, when `BUILTIN_AGENT_ENABLED=true` is in `app/.env`:

```bash
docker compose --profile prod --profile agent up -d --build
docker compose --profile dev --profile agent up -d --build
```

- Service `agent` (container `agent`), built from `app/agent/Dockerfile` with the stack, so its version always matches the server's. It joins only the network `agent`, shared with `frontend` (prod) or `proxy` (dev), and reaches Arbitaja through that nginx; it can't reach the database or the backend directly.
- Three named volumes, `agent-keys`, `agent-config` and `agent-state`, mounted into the backend (`backend` and `backend-dev`) and the agent under `BUILTIN_AGENT_DIR` (`/run/arbitaja-agent`). Compose creates them with any profile, empty and unused while the setting is off. The prod backend image owns `keys/` and `config/` (uid 10001), so new volumes take that owner.
- The backend refuses to start when the setting is on and it can't write `keys/` and `config/`.
- The agent has no `depends_on`: it retries until nginx answers.
- After an upgrade, use the applicable `up` command above to recreate the agent with its [init process](scoring-agent.md#how-it-runs). A restart of the old container does not apply the new setting.

What it does and how it is set up is in [scoring-agent.md](scoring-agent.md#server-built-in-agent).

The frontend image is built with only `VITE_APP_BASE_URL` and `VITE_APP_API_ENDPOINT` from `app/.env`, passed as build arguments; the build stops if either is missing. The rest of `.env` (passwords, keys) never enters the build. Change either value, then rebuild the frontend (`docker compose --profile prod build frontend`).

## Development

```bash
cd app
docker compose --profile dev build
docker compose --profile dev up -d
```

This serves the site on **port 3000** at `http://localhost:3000/`, with live reload. Port 3000 needs no admin rights, unlike port 80 on Linux. It uses more resources than production.

| Container | What it is |
| :--- | :--- |
| `dev_proxy` | nginx, published on host port 3000. It forwards `/` to the frontend (with WebSocket support for live reload), `/api/` to the backend, and `/swagger` and the schema path (default `/api-docs`) to the backend's API docs. |
| `dev_frontend` | Vite dev server on port 3000 inside the compose network (not published), with `frontend/src` mounted |
| `dev_backend` | Maven running the backend, with `backend/src` mounted. Restart the container to pick up Java changes. |
| `postgresql` | the same database as in production |
| `agent` | the Server Built-in Agent, with `--profile agent` ([above](#server-built-in-agent)); in dev it reaches Arbitaja at `http://proxy/api/` |

To reach the dev stack through a public name (for example behind the [SSL reverse proxy](#ssl-reverse-proxy)), set `VITE_APP_BASE_URL` in `app/.env` to that URL and rebuild `frontend-dev`: the Vite dev server only answers its own container name and the host in `VITE_APP_BASE_URL`.

The compose file works with Docker and with rootless Podman (`podman-compose`). The bind mounts are relabelled for SELinux (`:z`/`:Z`), so they also work on RHEL and Fedora hosts.

## Routing

Both profiles replace the public `/api` prefix with the internal path of the backend. At startup, nginx reads `SERVER_PORT`, `SERVER_BASE_PATH` and `API_DOCS_ENDPOINT` from Compose. The backend health check uses the same port and base path. After a change to these settings, run `docker compose --profile prod up -d` or `docker compose --profile dev up -d`. The images can stay the same.

With the default settings, the routes are as follows.

- `https://yourdomain.ee/api/v2/scoring/history` reaches the backend at `/v2/scoring/history`
- `/api/health` reaches the backend's `/health`

With `SERVER_PORT=9110` and `SERVER_BASE_PATH=/arbitaja`, the public address stays `/api/health`. The production proxy sends this request to `http://backend:9110/arbitaja/health`. The development proxy uses `backend-dev` and keeps `/swagger` and the configured schema public. Both proxies set the cookie path to `/` for the browser.

For example, with `API_DOCS_ENDPOINT=/openapi`, open `/openapi` for the schema and `/openapi/swagger-config` for the Swagger configuration. Keep the path separate from the application routes. The startup checks reject empty segments, `.`, `..` and wildcards. The paths `/health`, `/error`, `/login-user` and `/logout` are reserved. The proxy also reserves `/50x.html`. Avoid `/api`, `/v2`, `/swagger`, `/swagger-ui` and their subpaths.

Both profiles allow 5 MiB for `/api/v2/scoring/agent/outcomes`. A batch can contain 100 outcomes with 4,096 bytes in each output stream. JSON can use six bytes to represent one byte of output. Apply the same limit at the outer proxy to let a full batch through.

## Health check

`GET /api/health` returns `200` when the backend is up. The web app checks it when it starts, and shows "Loading backend" until it answers.

```bash
curl -fsS https://yourdomain.ee/api/health
```

The database and the database schema are ready once this returns `200`, because the schema is applied when the backend starts ([maintenance.md](maintenance.md)).

## SSL reverse proxy

The production stack speaks plain HTTP on port 8080. Put an SSL-terminating proxy in front of it on the same host. Hardening the proxy is the operator's responsibility; this is a minimal starting point.

### Firewall

Allow SSH, HTTP and HTTPS from outside, and loopback traffic so that the proxy can reach port 8080. Example nftables input chain:

```text
#!/usr/sbin/nft -f

flush ruleset

table inet filter {
        chain input {
                type filter hook input priority filter; policy drop
                ct state established,related accept
                iif "lo" accept comment "Allow loopback traffic so proxy > frontend works"
                tcp dport { 22, 80, 443 } accept comment "allow SSH/HTTP/HTTPS traffic"
        }
        chain forward {
                type filter hook forward priority filter;
        }
        chain output {
                type filter hook output priority filter;
        }
}
```

### nginx

```nginx
# HTTP: redirect to HTTPS
server {
        listen 80;
        server_name yourdomain.ee;
        return 302 https://yourdomain.ee$request_uri;
}

server {
        listen 443 ssl default_server;
        listen [::]:443 ssl default_server;
        server_name yourdomain.ee;

        ssl_certificate /etc/nginx/certs/web.crt;
        ssl_certificate_key /etc/nginx/certs/web.key;

        location / {
                location = /api/v2/scoring/agent/outcomes {
                        client_max_body_size 5m;
                        proxy_pass http://localhost:8080;
                }
                proxy_pass http://localhost:8080/;
                proxy_set_header Host $host;
                proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
                proxy_set_header X-Forwarded-Proto $scheme;
                add_header Strict-Transport-Security "max-age=31536000" always;
        }
}
```

The `X-Forwarded-Proto` line is required: the backend marks its cookies `Secure`, and uses the header to know the request came over HTTPS. `Strict-Transport-Security` belongs here, on the TLS proxy, not in the app's nginx.

**No TLS at all** (for example a closed venue network reached as `http://10.0.0.5:8080`): browsers drop `Secure` cookies over plain HTTP, so nobody can stay logged in. Set `SESSION_COOKIE_SECURE=false` in `.env` and restart the backend; the session cookie can then be read by anyone on that network, so use TLS whenever you can.

Set `VITE_APP_BASE_URL=https://yourdomain.ee/` in `.env` to the same domain, and rebuild the frontend ([configuration.md](configuration.md)).
