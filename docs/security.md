# Security

Audience: operators, reviewers; developers adding public endpoints · Describes: `application.yaml` (`app.public-apis`, `app.api-keys`, `app.REMEMBER_ME_KEY`), `common/security/SecurityConfig`, `common/security/ApiKeyAuthenticationFilter`, `pam/core/application/apikey/ApiKeyService`, the `@Requires*Permission` aspects, `db.changelog/data/seed-basic-data.xml` · Checked against code: 2026-12-12

## How requests are let in

1. **Public paths** (below) need no login.
2. **`POST /v2/scoring/history`** needs a personal API key in the `X-API-KEY` header instead of a login (see [The API keys](#the-api-keys)).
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

- Logging in is a form post to `/login-user` (`username`, `password`, `rememberMe`). It sets a session cookie, `Secure; HttpOnly; SameSite=Lax` unless `SESSION_COOKIE_SECURE=false` (then not `Secure`). CSRF tokens are off, so `SameSite=Lax` is what stops other sites from sending logged-in requests.
- Sessions are kept in a session registry. Resetting a user's password, renaming them or turning off their password login (by someone else) ends all their sessions; their next request gets `401 Your session was ended. Log in again.` The registry is in memory, so this holds for one backend instance.
- **Remember me** sets a `remember-me` cookie signed with `APP_REMEMBER_ME_KEY`. The cookie is valid for only 150 seconds. In production the backend won't start without a key of at least 32 characters that isn't the example value ([operations/configuration.md](operations/configuration.md)).
- **Failed logins are limited.** After 5 wrong passwords for one account from one address within 15 minutes, logins for it from there get `429 Too many failed logins. Try again in 15 minutes.` for 15 minutes. One address gets the same after 20 failures over all accounts, and one account after 30 failures from any address. A successful login clears its count. The counts are in memory (one backend instance) and a restart clears them. The client address is the real one: the backend reads `X-Forwarded-For` from the right and trusts only proxies on private networks (`.ai/decisions/0019.*`).
- Passwords are stored as bcrypt hashes.
- The backend logs each login attempt's username and address, never the password.
- A user whose **Can log in with a password** is off (`login_enabled = false`, for script accounts) gets `401` on login. Their API keys still work.

## The API keys

Scores are recorded with **personal API keys** ([app/add_history.md](app/add_history.md)). There is no shared server key.

- **Each key belongs to one user** and records scores as that user, within that user's permissions: the user needs `RECORD_SCORING_RESULTS`, checked on every request. The scoring history records who added each score.
- **Only one endpoint.** `common/security/ApiKeyAuthenticationFilter` reads `X-API-KEY` only on `POST /v2/scoring/history`. It authenticates that one request and creates no session. On every other path the header is ignored, so a key can't log in or call anything else. That endpoint, in turn, accepts only a key: a request without one gets `401`, even with a login session.
- **Stored as a hash.** The server keeps the SHA-256 hash of each key and its first 12 characters for display. The full key is shown once, when it is created.
- **Bounded.** Every key expires: 90 days by default, at most 365, and each user may have 10 active keys ([operations/configuration.md](operations/configuration.md)). A key can also be limited to one competition.
- **Who manages them.** Users with `RECORD_SCORING_RESULTS` create keys for themselves and revoke their own. Admins with `MANAGE_API_KEYS` create and revoke anyone's keys and see every key under **Admin → Users → API keys**. Creating and revoking keys is in the audit log.
- **It stops at once** when the key is revoked or expires, when its user loses `RECORD_SCORING_RESULTS`, or when the user is deleted (their keys are deleted with them).

## CORS

The backend accepts cross-origin requests with credentials from:

- the origin of `VITE_APP_BASE_URL`
- `http://localhost:3000`, for the Vite dev server

The production site is same-origin (the frontend and `/api` are served from one address), so CORS only matters for development.

## Keeping dependencies up to date

Known vulnerabilities in the libraries and images are found three ways:

- **Dependabot** (`.github/dependabot.yml`) checks Maven, npm and the Docker images every Monday and opens grouped pull requests against `devel`. Its security alerts are on GitHub under **Security → Dependabot**; they are turned on, and changing that needs a repository admin.
- `npm audit` in `app/frontend` lists vulnerable npm packages; `npm audit fix` updates the lockfile.
- A scanner that reads the lockfiles, such as OSV-Scanner or OWASP dependency-check, covers the backend too.

Every version is pinned, so an update is a reviewed change: run the checks in [contributing.md](contributing.md#updating-dependencies) before merging it. Java and Node move only to LTS versions. The licence choices (no commercial component library, Liquibase's FSL licence) are in `.ai/decisions/0021.*`.

## Before going live

- [ ] Set strong values for `POSTGRES_PASSWORD`, `ADMIN_PASSWORD` and `APP_REMEMBER_ME_KEY` **before the first start** ([operations/configuration.md](operations/configuration.md)). The backend refuses weak `ADMIN_PASSWORD` and `APP_REMEMBER_ME_KEY` values, but not a weak `POSTGRES_PASSWORD`.
- [ ] Leave `APP_ENVIRONMENT` unset. Production gets no sample accounts; on a server set up before December 2026, the `competitor` and `noRolesTestUser` accounts (password `123`) are kept but their login is turned off. Delete them under **Admin → Users** if nothing uses them.
- [ ] Serve the site only over HTTPS through the reverse proxy ([operations/deployment.md](operations/deployment.md)), and keep port 8080 closed to the outside.
- [ ] Use the `prod` profile. The `dev` profile exposes Swagger and the Vite dev server.
