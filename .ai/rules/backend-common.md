---
paths:
  - "app/backend/src/main/java/com/arbitaja/backend/ArbitajaBackendApplication.java"
  - "app/backend/src/main/java/com/arbitaja/backend/common/**"
  - "app/backend/src/main/java/com/arbitaja/backend/pam/adapter/in/security/**"
  - "app/backend/src/main/java/com/arbitaja/backend/scoring/adapter/in/web/security/**"
  - "app/backend/src/main/resources/application.yaml"
---

# Backend: shared infrastructure, security and configuration

## Entry point

`com.arbitaja.backend.ArbitajaBackendApplication` is a plain `@SpringBootApplication`. Its package is the root, so it component-scans, entity-scans and repository-scans every module without extra configuration. Don't add a second `@SpringBootApplication` or custom `scanBasePackages`.

## `common/` (shared by every module)

The `common` package must not import from `pam`, `competition` or `scoring`. Modules may import from `common`.

- `common/PagedResponse<T>`: the paged list response (`content`, `page`, `size`, `totalElements`, `totalPages`), built with `PagedResponse.from(page)`.
- `common/security/SecurityConfig`:
  - The list of public paths comes from `app.public-apis` in `application.yaml` (a comma-separated string). Add new public endpoints there, not in Java. Everything else needs an authenticated session.
  - Form login at `POST /login-user` (`username`, `password`, `rememberMe`, sent form-urlencoded). Success returns 200 `{"success":true}`, failure returns 401 `{"error":"Invalid username or password","message":"Invalid username or password"}`. `POST /logout` returns 200.
  - An unauthenticated request to a protected path gets **401** `{"error":"Unauthorized","message":"Authentication required"}` from a custom entry point. Don't remove it: Spring's default redirects to an HTML login page, the browser follows the redirect, and the frontend then receives a 200 HTML page as if the call had succeeded (a logged-out user would look logged in).
  - Session `IF_REQUIRED`, CSRF disabled, anonymous auth disabled.
  - Remember-me: cookie `remember-me`, parameter `rememberMe`, a short validity (150 s), and a key from `app.REMEMBER_ME_KEY` (default `somesecret`).
  - CORS allows `app.VITE_APP_BASE_URL` (reduced to its origin, so a trailing slash is fine) and `http://localhost:3000`, with credentials.
  - Passwords use `BCryptPasswordEncoder(10)`, which matches the `crypt(..., gen_salt('bf'))` hashes in the Liquibase seed.
  - `LoginLoggingFilter` logs the username of each `POST /login-user` attempt. It never logs the password.
- `common/web/HealthController`: `GET /health`, which the frontend polls at startup.
- `common/web/ErrorResponse`: `{error, message}`, the error shape every module's exception handler returns and the frontend's `ErrorResponse` type.
- `common/config/OpenApiConfig`: the API title, server URL (`app.BASE_URL` + `app.BASE_PATH`) and security schemes. It also adds `/login-user` and `/logout` to the OpenAPI spec, because Spring Security handles those and springdoc can't see them, and registers the `ErrorResponse` schema.

## Security adapters that live in modules

- **Login → PAM.** `pam/adapter/in/security/PamUserDetailsService` is the only `UserDetailsService`. It calls the `LoadUserCredentialsUseCase` port (`pam/core/application/auth/LoadUserCredentialsService`), which loads the user's bcrypt hash and **permission keys**. The Spring `GrantedAuthority`s are those keys (`ADMIN`, `VIEW_USERS`, …). Endpoint authorization doesn't read them: the module aspects ask PAM directly (see backend-hexagonal.md). Don't add `@PreAuthorize` checks.
- **API key → scoring.** `scoring/adapter/in/web/security/ApiKeyFilter` is a `@Component` servlet filter. It requires `X-API-KEY == app.API_KEY` on every path under `/v2/scoring/history` and returns 401 otherwise. Other paths pass straight through. `/v2/scoring/history` is in `app.public-apis`, so external tools (curl, Ansible) need no session; see `docs/app/add_history.md`.

## Configuration (`src/main/resources/application.yaml`)

Every value comes from an env var with a default:
- `server.port` ← `SERVER_PORT` (8080), `server.servlet.context-path` ← `SERVER_BASE_PATH` (`/`)
- datasource URL `jdbc:postgresql://${POSTGRES_URL}/${POSTGRES_DB}`, so **`POSTGRES_URL` is `host:port`**, not a JDBC URL
- `spring.jpa.hibernate.ddl-auto: none`, `open-in-view: true`, SQL logging on
- Liquibase master changelog `classpath:/db.changelog/db.changelog-master.xml`, with parameters `adminUsername`/`adminPasswordPlain` (← `ADMIN_USERNAME`/`ADMIN_PASSWORD`) and `competitorUsername`/`competitorPasswordPlain` (← `COMPETITOR_USERNAME`/`COMPETITOR_PASSWORD`, defaults `competitor`/`123`)
- springdoc: JSON at `/api-docs` (← `API_DOCS_ENDPOINT`), UI at `/swagger`
- `app.API_KEY`, `app.VITE_APP_BASE_URL`, `app.BASE_URL`, `app.BASE_PATH`, `app.public-apis`, and optionally `app.REMEMBER_ME_KEY`
