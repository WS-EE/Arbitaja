# Security

Audience: operators, reviewers; developers adding public endpoints · Describes: `application.yaml` (`app.public-apis`, `app.api-keys`, `app.REMEMBER_ME_KEY`), `common/security/SecurityConfig`, `common/security/ApiKeyAuthenticationFilter`, `pam/core/application/apikey/ApiKeyService`, `AgentAccountService`, `Passwords`, `AgentRequests`, `CheckRunControllerV2`, the `@Requires*Permission` aspects, `db.changelog/data/seed-basic-data.xml` · Checked against code: 2026-12-24

## How requests are let in

1. **Public paths** (below) need no login.
2. **`POST /v2/scoring/history`** needs a personal API key, and **`/v2/scoring/agent/**`** an agent key, in the `X-API-KEY` header instead of a login (see [The API keys](#the-api-keys)).
3. **Every other path** needs a login session. A request without one gets `401 {"error":"Unauthorized","message":"Authentication required"}`. It is never redirected to a login page; see `.ai/decisions/0005.*`.
4. **Permission keys.** Most endpoints then check the user's permission keys and answer `403` if they lack them; see [admin/users-roles-permissions.md](admin/users-roles-permissions.md).

## Public paths (`app.public-apis`)

| Path (behind `/api`) | Why it is public |
| :--- | :--- |
| `/login-user` | logging in |
| `/v2/signup` | anyone can ask for an account. Listing and approving signups needs a login and permission keys. |
| `/v2/scoring/dashboard/**` | the public score chart. The per-criterion results under it still need a login and `VIEW_SCORING_RESULTS`. |
| `/v2/competition/**` | anyone can list and open competitions. Competitors appear only by their public display name, and the organizer only by full name; full names, aliases and the organizer's username need `VIEW_COMPETITORS` and `VIEW_USERS`. Changing competitions needs a login and `MANAGE_COMPETITIONS`. |
| `/swagger`, `/swagger-ui/**`, `/api-docs/**` | API documentation, served only when `API_DOCS_ENABLED=true` (the dev profile). In production the backend has them off, and the prod nginx answers them with 404. |
| `/health` | the health check |

**On a public path, the endpoint's permission checks still apply.** Without a login, a check that needs a permission key answers `401 Authentication required`, the same as on any other path, in every module.

## Logins and cookies

The server checks [dynamic role limits](admin/users-roles-permissions.md#separation-of-duties) even if the user has selected no roles. In an existing conflict, the session cannot inherit permissions through the conflicting junior roles. Direct permissions remain available for repair.

- Logging in is a form post to `/login-user` (`username`, `password`, `rememberMe`). It sets a session cookie, `Secure; HttpOnly; SameSite=Lax` unless `SESSION_COOKIE_SECURE=false` (then not `Secure`). CSRF tokens are off, so `SameSite=Lax` is what stops other sites from sending logged-in requests.
- Sessions are kept in a session registry. Resetting a user's password, renaming them or turning off their password login (by someone else) ends all their sessions; their next request gets `401 Your session was ended. Log in again.` The registry is in memory, so this holds for one backend instance.
- **Remember me** sets a `remember-me` cookie signed with `APP_REMEMBER_ME_KEY`. The cookie is valid for only 150 seconds. In production the backend won't start without a key of at least 32 characters that isn't the example value ([operations/configuration.md](operations/configuration.md)).
- **Failed logins are limited.** After 5 wrong passwords for one account from one address within 15 minutes, logins for it from there get `429 Too many failed logins. Try again in 15 minutes.` for 15 minutes. One address gets the same after 20 failures over all accounts, and one account after 30 failures from any address. A successful login clears its count. The counts are in memory (one backend instance) and a restart clears them. The client address is the real one: the backend reads `X-Forwarded-For` from the right and trusts only proxies on private networks (`.ai/decisions/0019.*`).
- The server stores each password as a bcrypt hash. Use at least 8 characters for signup, direct account creation, password changes and resets. Existing passwords still work at login.
- The backend logs each login attempt's username and address, never the password. No other log line holds a password or an API or agent key either: creating a user logs only the username.
- Backend logs written between January 2026 and the fix in spec 0031 (December 2026) can hold the plain-text passwords of users created through `POST /v2/user/create` and `/v2/user/admin-create`. Delete those logs, and ask the users created in that time to change their passwords.
- A user whose **Can log in with a password** is off (`login_enabled = false`, for script accounts) gets `401` on login. Their API keys still work.

## The API keys

Scores are recorded with **personal API keys** ([app/add_history.md](app/add_history.md)), and scoring agents use **agent keys** ([app/scoring-agents.md](app/scoring-agents.md)). There is no shared server key. The two kinds are separate on purpose (`.ai/decisions/0020.*`).

- **Each key belongs to one user** and records scores as that user, within that user's permissions: the user needs `RECORD_SCORING_RESULTS`, checked on every request. The scoring history records who added each score.
- **Key authentication.** Use a personal key on `POST /v2/scoring/history`. Use an agent key on `/v2/scoring/agent/**`. For both paths, `SecurityConfig` selects a separate filter chain. `ApiKeyAuthenticationFilter` reads `X-API-KEY` for that request only. The server does not create a session or change an existing browser session ID. Password login still changes the session ID. A missing key or a key of the wrong type gives HTTP 401, even with a login cookie. Other paths ignore `X-API-KEY`.
- **Stored as a hash.** The server keeps the SHA-256 hash of each key and its first 12 characters for display. The full key is shown once, when it is created.
- **Limits.** By default, personal keys expire after 90 days. The maximum lifetime is 365 days. You can limit a personal key to one competition. Each user can have up to 10 active keys by default. See [configuration](operations/configuration.md). The limit includes personal keys and agent keys. Revoked and expired keys do not count.
- **Who manages them.** Users with `RECORD_SCORING_RESULTS` create keys for themselves and revoke their own. Admins with `MANAGE_API_KEYS` see every key under **Admin → Access → API keys**, and create and revoke the keys of users whose permissions in the key's scope they all hold themselves (403 otherwise, `.ai/decisions/0040.*`): a key acts as its owner, so a weaker admin can neither make one nor switch a stronger user's scripts off. Creating and revoking keys is in the audit log.
- **It stops at once** when the key is revoked or expires, when its user loses `RECORD_SCORING_RESULTS`, or when the user is deleted (their keys are deleted with them).
- **Agent accounts.** Each agent uses a script account with the `scorer` role in its competition. The account can use only agent keys. The server rejects password login and existing personal keys with HTTP 401. It refuses password resets, attempts to enable login and new personal keys with HTTP 409. To register a standalone agent, you need `MANAGE_SCORING_AGENTS` in the competition. The server creates the account for the Server Built-in Agent automatically. Each agent key works in one competition. By default, it expires 7 days after the competition ends. The server refuses requests from a disabled agent or an address outside its allowed range (HTTP 403). Keep the key on the agent host. It gives access to all checks, scripts and expected output in the competition.
- **Agent key renewal.** The old keys stay active until the agent first uses the new key or the old keys expire. Each active key counts towards `API_KEY_MAX_ACTIVE_PER_USER`. At the limit, manual renewal returns HTTP 409. The Server Built-in Agent keeps its working key and the server tries again during the next check.
- **Built-in key recovery.** If the key file is missing or has no active key, the server creates a replacement. At the limit, the server first revokes the oldest active agent keys for that account and competition. It revokes only as many as necessary for one replacement. The audit log records each revocation. A file read error delays recovery until the next check.

## Scoring agents and checks

- **Agents only connect out** (`.ai/decisions/0025.*`). The backend never runs commands and never connects into a competition network. A standalone agent's SSH keys and passwords stay in its configuration and are never sent to Arbitaja; the Server Built-in Agent is the exception (below). The agent checks SSH host keys as `host_key_checking` says: by default it trusts a host's first key and refuses a changed one; `strict` refuses unknown hosts, `off` checks nothing ([operations/scoring-agent.md](operations/scoring-agent.md#host-keys-and-jump-hosts), `.ai/decisions/0029.*`).
- **Changes to agent assignments.** After a wait for a score, the server verifies the current [assignment](app/scoring-agents.md#report-outcomes), the agent status and the allowed addresses. The previous agent cannot submit a result for a check that has moved to another agent.
- **Whoever can edit checks can run commands** on the agent host and, over SSH, on competitors' machines. That is why `MANAGE_SCORING_CHECKS` is its own key, every change is in the audit log with the script's SHA-256, and someone competing in the competition doesn't hold `VIEW_SCORING_CHECKS`, `MANAGE_SCORING_CHECKS` or `MANAGE_SCORING_AGENTS` there, even as an admin.
- Run output comes from competitors' machines and is shown as plain text only (`.ai/decisions/0006.*`).
- **The Server Built-in Agent** (spec 0042, `.ai/decisions/0037.*`) runs next to Arbitaja with SSH logins set in the browser. The risk taken: a compromise of the backend or of the server reaches every competition's SSH keys and passwords. What limits it:
  - Keys and passwords go from the request straight to a file on the `agent-config` volume (mode `0600`, under a name the backend generates), never to the database, a backup, an API response, the logs or the audit: those hold only the key's fingerprint and who set it when. The page never shows them again.
  - The agent processes each request to forget a host key once. A request for another host cannot remove a key that the agent learned again.
  - Each competition's logins are used only for that competition's checks. The server's default logins reach only the competitions an admin allows (`MANAGE_BUILTIN_AGENT`), because whoever sets up checks there chooses the addresses they are used on.
  - The agent container joins only a network with the stack's nginx, not the database or the backend, and runs local scripts as an unprivileged user that can't open the three volumes' folders. Whoever can edit checks in a competition can still run commands on the Arbitaja server as that user, and reach whatever the server reaches; firewall the server accordingly.
  - Its account and key are made by the backend with no actor, hold only `scorer` in one competition, and can't log in.
- **Set points and Release** (`PUT`/`DELETE …/hold`) use the login session like other screens, and accept only JSON bodies, so a form on another site can't send them.

## CORS

The backend accepts cross-origin requests with credentials from:

- the origin of `VITE_APP_BASE_URL`
- `http://localhost:3000`, for the Vite dev server

The production site is same-origin (the frontend and `/api` are served from one address), so CORS only matters for development.

## Keeping dependencies up to date

Known vulnerabilities in the libraries and images are found three ways:

- **Dependabot** (`.github/dependabot.yml`) checks Maven, npm, Go modules, GitHub Actions and the Docker images every Monday and opens grouped pull requests against `devel`. For images it skips versions our policy rules out (non-LTS Java and Node, nginx mainline, PostgreSQL majors); for the other ecosystems it skips nothing but TypeScript majors, so no security update is held back. Its security alerts are on GitHub under **Security → Dependabot**; they are turned on, and so are Dependabot security updates, which open a pull request against `main` for a vulnerable Maven, npm, Go or Actions dependency. Changing either needs a repository admin.
- `npm audit` in `app/frontend` lists vulnerable npm packages; `npm audit fix` updates the lockfile.
- A scanner that reads the lockfiles, such as OSV-Scanner or OWASP dependency-check, covers the backend too.

Every version is pinned, so an update is a reviewed change: run the checks in [contributing.md](contributing.md#updating-dependencies) before merging it. Java and Node move only to LTS versions. The licence choices (no commercial component library, Liquibase's FSL licence) are in `.ai/decisions/0021.*`.

## Before going live

- [ ] Set strong values for `POSTGRES_PASSWORD`, `ADMIN_PASSWORD` and `APP_REMEMBER_ME_KEY` **before the first start** ([operations/configuration.md](operations/configuration.md)). The backend refuses weak `ADMIN_PASSWORD` and `APP_REMEMBER_ME_KEY` values, but not a weak `POSTGRES_PASSWORD`.
- [ ] Leave `APP_ENVIRONMENT` unset. A new production database has no sample accounts. You can use a sample account name for the administrator on a new production installation. On an upgrade, check the `competitor` and `noRolesTestUser` accounts if the database received sample data. The migration disables password login for legacy sample accounts. Delete unused sample accounts under **Admin → People → Users**.
- [ ] Serve the site only over HTTPS through the reverse proxy ([operations/deployment.md](operations/deployment.md)), and keep port 8080 closed to the outside.
- [ ] Use the `prod` profile. The `dev` profile exposes Swagger and the Vite dev server.
- [ ] Leave `BUILTIN_AGENT_ENABLED` off unless competitions need the Server Built-in Agent; with it on, firewall what the server may reach, and back up the `agent-config` volume as carefully as the SSH keys themselves.
