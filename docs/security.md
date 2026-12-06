# Security

Audience: operators, reviewers; developers adding public endpoints · Describes: `application.yaml` (`app.public-apis`, `app.API_KEY`, `app.REMEMBER_ME_KEY`), `common/security/SecurityConfig`, `scoring/adapter/in/web/security/ApiKeyFilter`, the `@Requires*Permission` aspects, `db.changelog/data/seed-basic-data.xml` · Checked against code: 2026-12-06

## How requests are let in

1. **Public paths** (below) need no login.
2. **Every other path** needs a login session. A request without one gets `401 {"error":"Unauthorized","message":"Authentication required"}`. It is never redirected to a login page; see `.ai/decisions/0005.*`.
3. **Permission keys.** Most endpoints then check the user's permission keys and answer `403` if they lack them; see [admin/users-roles-permissions.md](admin/users-roles-permissions.md).

## Public paths (`app.public-apis`)

| Path (behind `/api`) | Why it is public |
| :--- | :--- |
| `/login-user` | logging in |
| `/v2/signup` | anyone can ask for an account. Listing and approving signups needs a login and permission keys. |
| `/v2/scoring/history` | external tools record scores. Protected by the `X-API-KEY` header instead of a login. |
| `/v2/scoring/dashboard/**` | the public score chart. The per-criterion results under it still need a login and `VIEW_SCORING_DASHBOARD`. |
| `/v2/competition/**` | anyone can list and open competitions. Changing them needs a login and `CREATE_UPDATE_COMPETITIONS`. |
| `/swagger`, `/swagger-ui/**`, `/api-docs/**` | API documentation. The prod nginx doesn't forward these paths, so they can't be reached in production. |
| `/health` | the health check |

**On a public path, the endpoint's permission checks still apply.** Without a login, a check that needs a permission key fails, but the answer isn't `401`:

- scoring endpoints answer `403 Authentication is required`
- signup endpoints answer `400`
- competition endpoints answer `500 An unexpected error occurred`

The request is refused either way. The wrong status codes are a known bug; see `.ai/specs/0002.*`.

## Logins and cookies

- Logging in is a form post to `/login-user` (`username`, `password`, `rememberMe`). It sets a session cookie.
- **Remember me** sets a `remember-me` cookie signed with `APP_REMEMBER_ME_KEY`. The cookie is valid for only 150 seconds. If `APP_REMEMBER_ME_KEY` is unset, the backend uses a built-in default, so **always set it**.
- Passwords are stored as bcrypt hashes.
- The backend logs each login attempt's username, never the password.

## The API key

- **One key per server.** `X-API-KEY` must equal `API_KEY` on every request under `/v2/scoring/history`.
- **What it allows.** The key allows only recording scores, but in any competition that is running.
- **Keep it secret.** Treat it like a password and change it if it leaks ([operations/maintenance.md](operations/maintenance.md)).

## CORS

The backend accepts cross-origin requests with credentials from:

- the origin of `VITE_APP_BASE_URL`
- `http://localhost:3000`, for the Vite dev server

The production site is same-origin (the frontend and `/api` are served from one address), so CORS only matters for development.

## Before going live

- [ ] Set strong values for `POSTGRES_PASSWORD`, `ADMIN_PASSWORD`, `API_KEY` and `APP_REMEMBER_ME_KEY` **before the first start** ([operations/configuration.md](operations/configuration.md)).
- [ ] Delete or re-password the seeded test accounts, `competitor` (password `123`) and `noRolesTestUser` (password `123`). The seed data is applied in every environment, production included.
- [ ] Serve the site only over HTTPS through the reverse proxy ([operations/deployment.md](operations/deployment.md)), and keep port 8080 closed to the outside.
- [ ] Use the `prod` profile. The `dev` profile exposes Swagger and the Vite dev server.
