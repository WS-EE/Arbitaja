# Security

Audience: operators, reviewers; developers adding public endpoints · Describes: `.github/dependabot.yml`, `application.yaml` (`app.public-apis`, `app.api-keys`, `app.REMEMBER_ME_KEY`), `common/security/SecurityConfig`, `common/security/ApiKeyAuthenticationFilter`, `pam/core/application/apikey/ApiKeyService`, `AgentAccountService`, `Passwords`, `AgentRequests`, `CheckRunControllerV2`, the `@Requires*Permission` aspects, `db.changelog/data/seed-basic-data.xml` · Checked against code: 2026-12-24

## How requests are let in

| Path | Authentication |
| :--- | :--- |
| [Public paths](#public-paths-apppublic-apis) | No login unless the endpoint checks permissions |
| `POST /v2/scoring/history` | [Personal API key](app/add_history.md) in `X-API-KEY` |
| `/v2/scoring/agent/**` | [Agent key](app/scoring-agents.md) in `X-API-KEY` |
| All other paths | Login session |

A session cannot replace an [API key](#the-api-keys). If a required login is missing, each module returns `401 {"error":"Unauthorized","message":"Authentication required"}` without a redirect (`.ai/decisions/0005.*`). Most endpoints also check [permissions](admin/users-roles-permissions.md) and return `403` for insufficient access.

## Public paths (`app.public-apis`)

| Path behind `/api` | Public access and restrictions |
| :--- | :--- |
| `/login-user` | Login |
| `/v2/signup` | Account requests. Lists and approvals require a login and permissions. |
| `/v2/scoring/dashboard/**` | Score chart. Criterion results require a login and `VIEW_SCORING_RESULTS`. |
| `/v2/competition/**` | Competition lists and details include public competitor names and the organizer's full name. Competitor full names and aliases require `VIEW_COMPETITORS`. The organizer username requires `VIEW_USERS`. Changes require a login and `MANAGE_COMPETITIONS`. |
| `/swagger/**`, `/swagger-ui/**`, `/api-docs`, `/api-docs/swagger-config` | Development API documentation. `API_DOCS_ENDPOINT` replaces `/api-docs` in the last two paths. Other subpaths require login. Production disables the documentation and nginx returns HTTP 404. |
| `/health` | Health check |

Endpoint permissions also apply on public paths. A missing login for a permission check gives `401 Authentication required`.

## Logins and cookies

- Submit a form to `/login-user` by POST (`username`, `password`, `rememberMe`). The session cookie uses `Secure; HttpOnly; SameSite=Lax`. Only `SESSION_COOKIE_SECURE=false` removes `Secure`. With CSRF tokens off, the app relies on `SameSite=Lax` to restrict authenticated cross-site requests.
- A password reset, rename or login deactivation by another user ends all sessions for that account. The next request gets `401 Your session was ended. Log in again.`
- **Remember me** signs a `remember-me` cookie with `APP_REMEMBER_ME_KEY`. For 150 seconds after login, the remember-me cookie can start a new session if you lose the session cookie. Logout clears it. It cannot replace an API key. Production requires [a minimum of 32 characters](operations/configuration.md). It rejects example keys.
- [Dynamic role limits](admin/users-roles-permissions.md#separation-of-duties) apply even without selected roles. For existing conflicts, the session excludes inheritance through conflicting junior roles. Direct permissions remain available for repairs.
- With **Can log in with a password** off (`login_enabled = false` for script accounts), login returns `401`. API keys continue to work.

The session registry and failure counts use memory on one backend instance. A restart clears the counts. In 15 minutes, any of these limits blocks the applicable logins for 15 minutes.

| Failed logins | Scope |
| :--- | :--- |
| 5 | One account at one address |
| 20 | All accounts at one address |
| 30 | One account across all addresses |

The response is `429 Too many failed logins. Try again in 15 minutes.` Success clears only the account and address pair. The backend reads `X-Forwarded-For` from the right and trusts only private network proxies (`.ai/decisions/0019.*`).

The backend stores bcrypt password hashes. Use a minimum of 8 characters for signup, direct creation, changes and resets. Existing passwords stay valid. Login logs contain the username and address. User creation logs only the username. Current logs exclude passwords and full API and agent keys.

**Older logs can contain passwords.** From January 2026 until the December fix (spec 0031), this risk applied to `POST /v2/user/create` and `/v2/user/admin-create`. Delete those logs. Ask affected users to change their passwords.

## The API keys

Arbitaja has no shared server key (`.ai/decisions/0020.*`). Each key acts as its owner. The server checks `RECORD_SCORING_RESULTS` on each request. Score history identifies the owner.

- **Authentication.** For the two [key paths](#how-requests-are-let-in), `SecurityConfig` selects a separate filter chain. `ApiKeyAuthenticationFilter` reads `X-API-KEY` for one request. A missing or incorrect key type gives HTTP 401 even with a login cookie. Other paths ignore this header.
- **Session ID.** Password login changes the session ID. Key authentication keeps the ID and creates no session.
- **Storage.** The server shows the full key once at creation. It stores the SHA-256 hash and first 12 characters for display.
- **[Lifetimes and limits](operations/configuration.md#api-key-limits).** You can restrict a personal key to one competition. The default lifetime is 90 days and the maximum is 365 days. The default limit of 10 active keys for each user includes personal and agent keys. Revoked and expired keys do not count.
- **Management.** Users with `RECORD_SCORING_RESULTS` can create personal keys. Users need only a login to list or revoke their own keys.
- **Administrator access.** With `MANAGE_API_KEYS`, administrators see all keys under **Admin → Access → API keys**. To create or revoke another user's key, they must also hold all the owner's permissions in the key's scope. Missing permissions give `403` (`.ai/decisions/0040.*`). The audit log records creation and revocation.
- **Access ends immediately** on expiry, revocation or loss of `RECORD_SCORING_RESULTS`. Deletion of a user removes the user's keys.

Each registered agent uses a script account with `scorer` in one competition. Only agent keys work. Standalone registration requires `MANAGE_SCORING_AGENTS` in that competition. The backend creates the Server Built-in Agent account automatically.

| Agent account operation | Result |
| :--- | :--- |
| Password login or existing personal key | HTTP 401 |
| Password reset, login activation or new personal key | HTTP 409 |
| Request from a disabled agent or outside allowed addresses | HTTP 403 |

Keep each agent key on its host. Protect it as a secret for **all checks, scripts and expected output in that competition**. The server sends only the checks in the agent's assignment. It can assign all checks to one agent. The key expires 7 days after competition end by default, subject to the maximum lifetime.

- **Renewal.** Older keys work until expiry or first use of the new key. Each counts toward `API_KEY_MAX_ACTIVE_PER_USER`. At the limit, manual renewal gives HTTP 409. The built-in agent keeps its working key. The server retries at the next check.
- **Built-in key recovery.** If the key file is missing or has no active key, the server creates a replacement. At the limit, it revokes only enough active agent keys for one replacement, oldest first, for that account and competition. The audit log records each revocation. A file read error delays recovery until the next check.

## Scoring agents and checks

Agents initiate all connections (`.ai/decisions/0025.*`). The backend does not run commands or connect to competition networks. Standalone agents keep SSH keys and passwords locally.

- [Host key checks](operations/scoring-agent.md#host-keys-and-jump-hosts) follow `host_key_checking` (`.ai/decisions/0029.*`). The default trusts the first key and rejects changes. `strict` rejects unknown hosts. `off` skips checks.
- After a wait for a score, the server checks the current [assignment](app/scoring-agents.md#report-outcomes), agent status and allowed addresses again. It rejects outcomes from a previous agent after reassignment.
- **Check editors can run commands** on the agent host and over SSH on competitor machines. This requires a separate permission, `MANAGE_SCORING_CHECKS`. The audit log records changes and script SHA-256 values. All competitors (also administrators) lose `VIEW_SCORING_CHECKS`, `MANAGE_SCORING_CHECKS` and `MANAGE_SCORING_AGENTS` in their competition.
- The app shows output from competitor machines only as plain text (`.ai/decisions/0006.*`).
- **Set points** and **Release** use the login session. Use only JSON for request bodies. **Set points** requires a JSON body (`PUT`). **Release** needs no body (`DELETE …/hold`). A standard HTML form on another site cannot send these requests.

**Server Built-in Agent** (spec 0042, `.ai/decisions/0037.*`). Browser setup sends SSH credentials to the server. A compromise of the server or backend can expose all competition SSH keys and passwords.

- The backend writes secrets directly to generated files on `agent-config` (mode `0600`). They do not enter the database, database backups, responses, logs or audit records. After a save, the page shows only the fingerprint, user and time.
- The agent processes each host key removal request once. Requests for other hosts cannot remove a key that the agent learned again.
- Each competition uses only its own logins and server defaults that an administrator permits (`MANAGE_BUILTIN_AGENT`). Check editors select the target addresses.
- The container shares a network only with nginx. Local scripts run without privileges or access to the three volume directories. Check editors can run commands as that user and reach systems accessible from the server. Restrict access with the server firewall.
- The backend creates each account and key without a user action. The account has only `scorer` in one competition and cannot log in.

## CORS

The backend permits requests with credentials from the origin of `VITE_APP_BASE_URL` and the Vite development origin `http://localhost:3000`. Production serves the frontend and `/api` from one origin, so CORS is necessary only for development.

## Keeping dependencies up to date

Keep Dependabot alerts and security updates on in the repository settings. Check **Security → Dependabot**. Dependabot opens security pull requests against `main` when a fix exists. The [rules for `devel`](contributing.md#updating-dependencies) apply [only to version updates](https://docs.github.com/en/code-security/reference/supply-chain-security/dependabot-options-reference#target-branch).

Run `npm audit` in `app/frontend`. Use a backend scanner such as OWASP Dependency-Check. Review changes before the merge. See decision 0021 for licenses and the Liquibase exception.

## Before going live

- [ ] Before first start, set strong `POSTGRES_PASSWORD`, `ADMIN_PASSWORD` and `APP_REMEMBER_ME_KEY` values. [Startup checks](operations/configuration.md) reject weak administrator passwords and remember-me keys. They do not check database password strength.
- [ ] Leave `APP_ENVIRONMENT` unset. New installations have no sample accounts and permit a sample name for the administrator. Upgrades disable password login for legacy sample accounts. If the database received sample data, check `competitor` and `noRolesTestUser`. Delete unused accounts under **Admin → People → Users**.
- [ ] Serve only HTTPS through the [reverse proxy](operations/deployment.md#ssl-reverse-proxy). Block external access to port 8080.
- [ ] Use `prod`. The `dev` profile exposes Swagger and Vite.
- [ ] Leave `BUILTIN_AGENT_ENABLED` off unless necessary. If enabled, restrict outbound traffic with the firewall. Protect [`agent-config` backups](operations/maintenance.md#backups) like SSH keys.
