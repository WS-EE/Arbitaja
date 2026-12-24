---
paths:
  - "app/backend/src/main/java/com/arbitaja/backend/ArbitajaBackendApplication.java"
  - "app/backend/src/main/java/com/arbitaja/backend/common/**"
  - "app/backend/src/main/java/com/arbitaja/backend/pam/adapter/in/security/**"
  - "app/backend/src/main/java/com/arbitaja/backend/scoring/adapter/in/web/security/**"
  - "app/backend/src/main/resources/application.yaml"
  - "docs/security.md"
  - "docs/operations/configuration.md"
---

# Backend: shared infrastructure, security and configuration

## Entry point

`com.arbitaja.backend.ArbitajaBackendApplication` is a plain `@SpringBootApplication`. Its package is the root, so it component-scans, entity-scans and repository-scans every module without extra configuration. Don't add a second `@SpringBootApplication` or custom `scanBasePackages`.

## `common/` (shared by every module)

The `common` package must not import from `pam`, `competition` or `scoring`. Modules may import from `common`.

- `common/PagedResponse<T>`: the paged list response (`content`, `page`, `size`, `totalElements`, `totalPages`), built with `PagedResponse.from(page)`.
- `common/security/SecurityConfig`:
  - The list of public paths comes from `app.public-apis` in `application.yaml` (a comma-separated string). Add new public endpoints there, not in Java, and add a row with the reason to `docs/security.md`. Everything else needs an authenticated session.
  - Form login at `POST /login-user` (`username`, `password`, `rememberMe`, sent form-urlencoded). Success returns 200 `{"success":true}`, failure returns 401 `{"error":"Invalid username or password","message":"Invalid username or password"}`. `POST /logout` returns 200.
  - An unauthenticated request to a protected path gets **401** `{"error":"Unauthorized","message":"Authentication required"}` from a custom entry point. Don't remove it: Spring's default redirects to an HTML login page, the browser follows the redirect, and the frontend then receives a 200 HTML page as if the call had succeeded (a logged-out user would look logged in). See `decisions/0005.*`.
  - Session `IF_REQUIRED`, CSRF disabled, anonymous auth disabled.
  - Behind proxies: `server.request.header.forwarded.strategy: web-server` with `naming: x-forwarded` (Tomcat's `RemoteIpValve`; Boot 4.2's replacement for `server.forward-headers-strategy: native`), so `X-Forwarded-*` from the prod nginx set the scheme and client address, read from the right past private-network proxies. Don't switch to `framework`: it takes the leftmost, client-written address (`decisions/0019.*`). Cookies come from `server.servlet.session.cookie` (`secure: ${SESSION_COOKIE_SECURE:true}`, `http-only`, `same-site: lax`); the remember-me cookie follows the same `secure` setting (`useSecureCookie`). springdoc is off unless `API_DOCS_ENABLED=true`.
  - Sessions: `sessionManagement().maximumSessions(-1).sessionRegistry(sessionRegistry())` with an `HttpSessionEventPublisher`, so PAM can end a user's sessions (spec 0016). An ended session's next request gets 401 JSON `Your session was ended. Log in again.` from the expired-session strategy. The registry is in memory (one backend instance).
  - Remember-me: cookie `remember-me`, parameter `rememberMe`, a short validity (150 s), and a key from `app.REMEMBER_ME_KEY` through `StartupSafetyChecks.rememberMeKey` (no default: production refuses a missing, short or example key; dev and test get a random one). Keep the shared authentication manager as the browser chain's parent so Spring can also register its remember-me provider. `RememberMeE2ETests` checks a request with the cookie alone.
  - `LoginThrottleFilter` (before `UsernamePasswordAuthenticationFilter`) answers 429 JSON with `Retry-After` while `LoginThrottle` holds a lock; the form login's success and failure handlers feed it. Limits and keys are in `docs/security.md`; the counts are in memory, so they hold for one backend instance.
  - CORS allows `app.VITE_APP_BASE_URL` (reduced to its origin, so a trailing slash is fine) and `http://localhost:3000`, with credentials.
  - Passwords use `BCryptPasswordEncoder(10)`, which matches the `crypt(..., gen_salt('bf'))` hashes in the Liquibase seed.
  - `LoginLoggingFilter` logs the username and client address of each `POST /login-user` attempt. It never logs the password.
- `common/web/HealthController`: `GET /health`, which the frontend polls at startup.
- `common/web/RequestErrorHandler`: a global `@RestControllerAdvice` extending `ResponseEntityExceptionHandler`, ordered `HIGHEST_PRECEDENCE`, so it runs before the module handlers (`HIGHEST_PRECEDENCE + 10`), whose catch-all `Exception` handler would answer Spring's request errors with 500. It answers them with their real status in the `ErrorResponse` shape, 400s as `Invalid input` with a message naming the field or parameter and never a class name. An unknown `sort` on an `@Query` list arrives as Hibernate's `PathElementException` inside `InvalidDataAccessApiUsageException`; any other cause of that wrapper stays 500. Add only framework errors here; domain exceptions belong to the module handlers (spec 0002).
- `common/web/ErrorResponse`: `{error, message}`, the error shape every module's exception handler returns and the frontend's `ErrorResponse` type.
- `common/web/ModuleExceptionHandler` (spec 0032): the abstract base of the three module handlers, with no annotations of its own. It answers `IllegalArgumentException` (400), `DataIntegrityViolationException` (409, through `DataIntegrityMessages`) and any other `Exception` (500, `An unexpected error occurred`, the cause only in the log), and gives every module the same `error` labels through `domainError(ex, status, duplicate)`: `Object not found` (404), `Forbidden` (403), `Invalid input` (400), `Duplicate entry` (a `DuplicateEntityException`), `Data conflict` (a constraint), `Domain error` (any other status), `Internal server error`. 4xx answers are logged at WARN with the message and no stack trace; 500s at ERROR with it.
- `common/web/DataIntegrityMessages`: turns a constraint violation into a readable message (a delete blocked by rows that refer to it, an insert referring to a missing row, a duplicate, a missing required field). Its table names must follow the schema: add a readable name for a new table.
- `common/persistence/NativeValues`: converts native query columns (`integer`, `longValue`, `decimal`, `bool`, `text`, `uuid`, `instant`, `timestamp`, `intArray`), whose Java types depend on the driver. Every persistence adapter that reads native rows uses it; never cast `(Number)` by hand.
- `common/config/AppEnvironment` (`app.environment` = `APP_ENVIRONMENT`: `production` by default, `dev`, `test`; also the Liquibase context) and `StartupSafetyChecks`: in production the backend refuses unsafe settings by throwing `UnsafeConfigurationException`, which `UnsafeConfigurationFailureAnalyzer` (registered in `META-INF/spring.factories`) prints as a short report naming the setting. `AdminSeedPasswordCheck` checks `ADMIN_PASSWORD` just before Liquibase, only while the admin isn't seeded. `SeedChangeLogCustomizer` sets the conditions for the existing seed files before Liquibase checks them (see `database.md`). What is refused is in `docs/operations/configuration.md`; add new production-only checks there and in `StartupSafetyChecks` (`decisions/0019.*`).
- `common/config/OpenApiConfig`: the API title, server URL (`app.BASE_URL` + `app.BASE_PATH`) and security schemes. It also adds `/login-user` and `/logout` to the OpenAPI spec, because Spring Security handles those and springdoc can't see them, and registers the `ErrorResponse` schema.

## Security adapters that live in modules

- **Login → PAM.** `pam/adapter/in/security/PamUserDetailsService` is the only `UserDetailsService`. It calls the `LoadUserCredentialsUseCase` port (`pam/core/application/auth/LoadUserCredentialsService`), which loads the user's bcrypt hash and **permission keys**. The Spring `GrantedAuthority`s are those keys (`ACCESS_ADMIN_PANEL`, `VIEW_USERS`, …). Endpoint authorization doesn't read them: the module aspects ask PAM directly (see backend-hexagonal.md). Don't add `@PreAuthorize` checks.
- **API keys → PAM** (spec 0005 phase 3 and spec 0023, `decisions/0020.*`). `SecurityConfig` selects a stateless Spring Security chain with `ApiKeyAuthenticationFilter` for the two types of key requests. Keep session ID rotation on the login chain only. The key filter accepts personal (`score`) keys on `POST /v2/scoring/history`, agent keys on `/v2/scoring/agent/**`. There, no `X-API-KEY` → 401, a key of the other kind → 401, else it authenticates an `ApiKeyAuthenticationToken` (carrying the user, the competition limit and the kind) through the `AuthenticationManager` and puts it in the security context for that request only (no session). A key, or a login session, on any other path is ignored and gets no access; a session on a key-only path gets 401. `SecurityConfig.authenticationManager` registers every `AuthenticationProvider` bean; PAM's `pam/adapter/in/security/ApiKeyAuthenticationProvider` calls `AuthenticateApiKeyUseCase` (`ApiKeyService`: SHA-256 lookup, active keys only, `last_used_at`; the first use of a renewed agent key revokes the agent's older keys). The start-up warning "Global AuthenticationManager configured with an AuthenticationProvider bean" is expected; password login still goes through `PamUserDetailsService`. `ScoringHistoryControllerV2` and `AgentApiControllerV2` read the user and competition limit from the token; the services check the limit and `RECORD_SCORING_RESULTS` through CheckAccess. Key settings are `app.api-keys.*`, validated at start-up by `pam/adapter/config/ApiKeySettingsConfig`. What users and admins can do with keys is in `docs/app/add_history.md`, `docs/app/scoring-agents.md` and `docs/security.md`.
- **Agent accounts → PAM.** Registering an agent goes through PAM's `AgentAccountService` (via scoring's `PamAgentAccountGatewayAdapter`): a user `agent-<competition id>-<name>` with `login_enabled = false` and the email `<username>@agents.invalid` (personal data needs one), the `scorer` role in that competition only, and an agent key, audited. The actor needs `MANAGE_SCORING_AGENTS` in the competition, not the keys of `scorer`, so organisers can register agents (`decisions/0033.*`). The gateway turns PAM's `DomainException`s into scoring ones with the same status, so PAM's refusals are 403 or 409, never 500.
- **Scheduling** is turned on in `common/config/SchedulingConfig` (`@EnableScheduling`). The jobs are the daily purge of deleted data (`app.deleted-data.purge-cron`, spec 0024, `decisions/0027.*`) and the built-in agent's reconcile (`scoring/adapter/in/scheduling/BuiltinAgentReconcileJob`, at start-up and every `app.builtin-agent.reconcile-interval`, spec 0042).
- **Password login can be turned off per user** (`user.login_enabled`): `PamUserDetailsService` marks such users disabled, so login fails with 401; their keys still work.

## Configuration (`src/main/resources/application.yaml`)

Every value comes from an env var with a default. The settings, their defaults and what they do are listed in `docs/operations/configuration.md`; update it when you add or change one. Agent-relevant points:

- datasource URL is `jdbc:postgresql://${POSTGRES_URL}/${POSTGRES_DB}`, so **`POSTGRES_URL` is `host:port`**, not a JDBC URL
- `spring.jpa.hibernate.ddl-auto: none`, `open-in-view: true`, SQL logging on
- Liquibase master changelog `classpath:/db.changelog/db.changelog-master.xml`; its parameters (`adminUsername`, `adminPasswordPlain`, `competitorUsername`, `competitorPasswordPlain`) come from the env
- springdoc: JSON at `/api-docs` (← `API_DOCS_ENDPOINT`), UI at `/swagger`
