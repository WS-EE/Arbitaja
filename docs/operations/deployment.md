# Deployment

Audience: operators · Describes: `app/docker-compose.yaml`, `app/docker-build/**` (Dockerfiles, `19-backend.envsh`, `dev/nginx.conf`, `prod/nginx.conf`), `common/web/HealthController`, `app/agent/Dockerfile` · Checked against code: 2026-12-24

Docker Compose uses the `dev` or `prod` profile in `app/docker-compose.yaml`. [Create `app/.env`](configuration.md) first. Run commands from `app/`. On Linux, add `sudo` if you are outside the `docker` group.

## Production

```bash
cd app
docker compose --profile prod build
docker compose --profile prod up -d
```

Put an [SSL reverse proxy](#ssl-reverse-proxy) in front of **port 8080**. Forward `/api/v2/scoring/agent/…` like other API requests. Arbitaja checks [allowed addresses](../app/scoring-agents.md#agent-keys) against the address from `X-Forwarded-For`.

A [standalone scoring agent](scoring-agent.md) (`app/agent/`, spec 0023) usually connects from the competition network to Arbitaja over HTTPS. Only the [Server Built-in Agent](#server-built-in-agent) runs with the stack.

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

| Container | Function |
| :--- | :--- |
| `frontend` | nginx serves the web app on port 8080 and forwards `/api/` to the backend. |
| `backend` | Spring Boot API from `app/backend` |
| `postgresql` | PostgreSQL 19 in `app/database_data/` (files in `database_data/19/docker`) |

The production frontend build requires `VITE_APP_BASE_URL` and `VITE_APP_API_ENDPOINT` from `app/.env` as arguments. The build excludes all other values, such as passwords and keys. After a change to either argument, run `docker compose --profile prod build frontend`.

The production backend rejects the example [configuration](configuration.md) until you change `ADMIN_PASSWORD` and `APP_REMEMBER_ME_KEY`. It starts when PostgreSQL accepts connections. The frontend starts when the backend answers `/health`. Check service health with `docker compose ps`.

The backend runs as `arbitaja` (unprivileged, UID 10001). It logs to standard output and writes only to `/tmp` and the optional agent volumes.

Production nginx applies these controls.

- Swagger UI and OpenAPI JSON require `API_DOCS_ENABLED=true`. Only dev sets it. Production nginx returns 404 for `/api/swagger`, `/api/swagger-ui/…`, `/api/api-docs` and the configured schema and subpaths under `/api`.
- Each response includes `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: same-origin` and `Content-Security-Policy`. The policy limits scripts, styles, images, fonts and API calls to the site. It also permits inline styles for ECharts and data URLs for images and fonts. The browser blocks external resources and external frames unless you permit them in `docker-build/prod/nginx.conf`.
- nginx forwards `X-Real-IP`, `X-Forwarded-For` and the outer proxy's `X-Forwarded-Proto`. The backend reads `X-Forwarded-For` from the right and trusts only private network proxies. To prevent false client addresses in [login limits](../security.md#logins-and-cookies), append the address with `$proxy_add_x_forwarded_for` at the outer proxy.

### Server Built-in Agent

Set `BUILTIN_AGENT_ENABLED=true` in `app/.env` (spec 0042). Add the `agent` profile to the applicable stack.

```bash
docker compose --profile prod --profile agent up -d --build
docker compose --profile dev --profile agent up -d --build
```

- Compose builds the `agent` service and container from `app/agent/Dockerfile` with the server for version compatibility.
- The agent joins only the `agent` network. It connects through nginx (`frontend` in prod or `proxy` in dev), without direct database or backend access. It retries until nginx responds and needs no `depends_on`.
- Compose mounts `agent-keys`, `agent-config` and `agent-state` under `BUILTIN_AGENT_DIR` (`/run/arbitaja-agent`) in the agent and backend (`backend` or `backend-dev`). All profiles define these volumes. They stay unused when the setting is off.
- New `keys/` and `config/` volumes inherit UID 10001 from the production backend image. With the agent enabled, the backend requires write access to the two volumes to start.
- After an upgrade, recreate the agent with the applicable `up` command above. A restart alone cannot add the [init process](scoring-agent.md#how-it-runs).

See [Server Built-in Agent setup](scoring-agent.md#server-built-in-agent).

## Development

```bash
cd app
docker compose --profile dev build
docker compose --profile dev up -d
```

Open `http://localhost:3000/` for live reload. Development uses more resources than production. On Linux, **port 3000** needs no administrator rights, unlike port 80.

| Container | Function |
| :--- | :--- |
| `dev_proxy` | nginx on host port 3000 forwards `/` to Vite with WebSocket support. It forwards `/api/`, `/swagger` and the schema (default `/api-docs`) to the backend. |
| `dev_frontend` | Vite on internal port 3000 with `frontend/src` mounted |
| `dev_backend` | Maven runs the backend with `backend/src` mounted. Restart the container after Java changes. |
| `postgresql` | Same database as production |
| `agent` | [Optional agent](#server-built-in-agent) with `--profile agent`. It connects to `http://proxy/api/`. |

For a public host name, set `VITE_APP_BASE_URL` in `app/.env` to the public URL. Rebuild `frontend-dev`. The Vite configuration lists only the container name and the configured host.

Compose supports Docker and rootless Podman (`podman-compose`). The bind mounts use SELinux labels (`:z`/`:Z`) for RHEL and Fedora.

## Routing

The two profiles replace `/api` with the internal backend path and set the browser cookie path to `/`. At startup, nginx reads `SERVER_PORT`, `SERVER_BASE_PATH` and `API_DOCS_ENDPOINT` from Compose. The backend health check uses the same port and base path. After changes, run `docker compose --profile prod up -d` or `docker compose --profile dev up -d`. No rebuild is necessary.

| Public request | Backend destination |
| :--- | :--- |
| `https://yourdomain.ee/api/v2/scoring/history` | `/v2/scoring/history` by default |
| `/api/health` | `/health` by default |
| `/api/health` with `SERVER_PORT=9110` and `SERVER_BASE_PATH=/arbitaja` | `http://backend:9110/arbitaja/health` in production. Development uses `backend-dev`. |

Development keeps `/swagger` and the configured schema public. With `API_DOCS_ENDPOINT=/openapi`, use `/openapi` for the schema and `/openapi/swagger-config` for Swagger configuration.

Keep the schema path separate from app routes. Startup checks reject empty segments, `.`, `..` and wildcards. Reserved paths include `/health`, `/error`, `/login-user`, `/logout` and, at the proxy, `/50x.html`. Avoid `/api`, `/v2`, `/swagger`, `/swagger-ui` and their subpaths.

The two profiles permit 5 MiB for `/api/v2/scoring/agent/outcomes`. Set the same limit on the outer proxy. A batch can include 100 outcomes with 4,096 bytes for each output stream. JSON can use six bytes for each output byte.

## Health check

The web app shows “Loading backend” until `GET /api/health` returns `200`. At startup, this indicates that the backend has applied the [database schema](maintenance.md) and can answer requests.

```bash
curl -fsS https://yourdomain.ee/api/health
```

## SSL reverse proxy

Production uses plain HTTP on port 8080. Install a TLS proxy on the same host. The operator must secure the proxy beyond this minimum example.

### Firewall

Allow external SSH, HTTP and HTTPS. Permit loopback traffic to port 8080. This example uses nftables.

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

Keep `X-Forwarded-Proto` so the backend detects HTTPS for `Secure` cookies. Set `Strict-Transport-Security` on the outer TLS proxy only.

Without TLS (for example `http://10.0.0.5:8080` on a closed network), browsers discard `Secure` cookies and users lose their sessions. For plain HTTP only, set `SESSION_COOKIE_SECURE=false` in `.env`. Restart the backend. Anyone on that network can then read the session cookie. Use TLS whenever possible.

Set `VITE_APP_BASE_URL=https://yourdomain.ee/` in `.env` to match the site. [Rebuild the frontend](configuration.md).
