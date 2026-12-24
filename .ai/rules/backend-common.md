---
paths:
  - "app/backend/src/main/java/com/arbitaja/backend/ArbitajaBackendApplication.java"
  - "app/backend/src/main/java/com/arbitaja/backend/common/**"
  - "app/backend/src/main/java/com/arbitaja/backend/pam/adapter/in/security/**"
  - "app/backend/src/main/java/com/arbitaja/backend/pam/adapter/config/ApiKeySettingsConfig.java"
  - "app/backend/src/main/java/com/arbitaja/backend/scoring/adapter/in/web/agent/AgentApiControllerV2.java"
  - "app/backend/src/main/java/com/arbitaja/backend/scoring/adapter/in/web/history/ScoringHistoryControllerV2.java"
  - "app/backend/src/main/resources/application.yaml"
---

# Backend infrastructure and security

Keep `com.arbitaja.backend.ArbitajaBackendApplication` as the only `@SpringBootApplication`. Its root package covers component, entity and repository scans for all modules. Do not set `scanBasePackages`. Modules can import `common`. Do not import `pam`, `competition` or `scoring` in `common`.

## Browser security

Use `common/security/SecurityConfig`. Define public paths only in `app.public-apis` in `application.yaml` (comma-separated). For each new public endpoint, add its reason to [security](../../docs/security.md). Other browser paths require an authenticated session. See the separate key chain below.

- `POST /login-user` takes form-urlencoded `username`, `password` and `rememberMe`. Success returns 200 `{"success":true}`. Failure returns 401 `{"error":"Invalid username or password","message":"Invalid username or password"}`. `POST /logout` returns 200.
- Keep the custom entry point for protected paths. Without authentication return 401 `{"error":"Unauthorized","message":"Authentication required"}`. The default Spring redirect returns an HTML login page with 200 after browser redirection. The frontend can mistake this for a successful login (`decisions/0005.*`).
- Use session `IF_REQUIRED`. Keep CSRF and anonymous authentication off. CORS permits credentials for `app.VITE_APP_BASE_URL` (origin only, trailing slash permitted) and `http://localhost:3000`.
- For production nginx, use `server.request.header.forwarded.strategy: web-server` with `naming: x-forwarded`. In Boot 4.2 this replaces `server.forward-headers-strategy: native`. Tomcat `RemoteIpValve` reads `X-Forwarded-*` for scheme and address from the right, past private proxies. Do not use `framework`. It accepts the leftmost client-supplied address (`decisions/0019.*`).
- Use `server.servlet.session.cookie` with `secure: ${SESSION_COOKIE_SECURE:true}`, `http-only` and `same-site: lax`. Apply the same `secure` setting to remember-me (`useSecureCookie`).
- Register `sessionManagement().maximumSessions(-1).sessionRegistry(sessionRegistry())` and `HttpSessionEventPublisher` for PAM session termination (spec 0016). On the next request the expiration strategy returns 401 JSON `Your session was ended. Log in again.`. The registry uses memory in one backend instance.
- Use cookie `remember-me`, parameter `rememberMe` and validity 150 s. Get `app.REMEMBER_ME_KEY` through `StartupSafetyChecks.rememberMeKey`. Production rejects missing, short and example keys. Dev and test get random keys. Keep the shared authentication manager as browser chain parent for Spring's remember-me provider. `RememberMeE2ETests` checks the cookie alone.
- Run `LoginThrottleFilter` before `UsernamePasswordAuthenticationFilter`. During a `LoginThrottle` lock, return 429 JSON with `Retry-After`. Feed login success and failure to the throttle. Counts apply to one backend instance in memory. See [limits](../../docs/security.md#logins-and-cookies).
- Use `BCryptPasswordEncoder(10)` to match Liquibase `crypt(..., gen_salt('bf'))` hashes. `LoginLoggingFilter` logs the username and client address on every `POST /login-user` attempt. Do not log passwords.

## Adapters and keys

`pam/adapter/in/security/PamUserDetailsService` is the only `UserDetailsService`. It calls `LoadUserCredentialsUseCase` (`pam/core/application/auth/LoadUserCredentialsService`) for the bcrypt hash and permission keys. These keys supply `GrantedAuthority` (`ACCESS_ADMIN_PANEL`, `VIEW_USERS`). Module aspects call PAM directly (`backend-hexagonal.md`). Do not add `@PreAuthorize`. With `user.login_enabled` off, password login fails (401) but keys continue to work.

- Use the stateless `ApiKeyAuthenticationFilter` chain for key requests (`decisions/0020.*`, specs 0005 phase 3 and 0023). Rotate session IDs only on the login chain. Accept personal (`score`) keys only on `POST /v2/scoring/history` and agent keys only on `/v2/scoring/agent/**`. Missing `X-API-KEY`, incorrect key type or a session alone gives 401. Ignore keys on other paths.
- Use `AuthenticationManager` to authenticate `ApiKeyAuthenticationToken` (user, competition limit and kind). Keep it in the security context for one request only. Do not create a session.
- `SecurityConfig.authenticationManager` registers all `AuthenticationProvider` beans. `pam/adapter/in/security/ApiKeyAuthenticationProvider` calls `AuthenticateApiKeyUseCase`. `ApiKeyService` finds active keys by SHA-256 and updates `last_used_at`. First use of a renewed agent key revokes older keys for that agent. Expect "Global AuthenticationManager configured with an AuthenticationProvider bean" at startup. Password login continues to use `PamUserDetailsService`.
- `ScoringHistoryControllerV2` and `AgentApiControllerV2` read the user and competition limit from the token. Services check the limit and `RECORD_SCORING_RESULTS` through CheckAccess. `pam/adapter/config/ApiKeySettingsConfig` validates `app.api-keys.*` at startup. See [personal keys](../../docs/app/add_history.md), [agent keys](../../docs/app/scoring-agents.md) and [security](../../docs/security.md).
- For registration, scoring calls PAM's `AgentAccountService` through `PamAgentAccountGatewayAdapter`. Create `agent-<competition id>-<name>` with `login_enabled = false` and required email `<username>@agents.invalid`. Give it `scorer` only in this competition and an agent key. Audit registration.
- Organizers need only competition `MANAGE_SCORING_AGENTS` (`decisions/0033.*`). Map PAM `DomainException` to the scoring equivalent with the same status (403 or 409). Do not return 500 for these refusals.

## Responses and persistence

- `common/web/HealthController` serves `GET /health`. The frontend polls it at startup. For `common/PagedResponse<T>` use `PagedResponse.from(page)` (`content`, `page`, `size`, `totalElements`, `totalPages`).
- Use `common/web/ErrorResponse` (`{error, message}`) in each module and the frontend `ErrorResponse` type.
- `common/web/RequestErrorHandler` extends `ResponseEntityExceptionHandler`. Run this global `@RestControllerAdvice` at `HIGHEST_PRECEDENCE`, before module handlers (`HIGHEST_PRECEDENCE + 10`). With lower priority, the module catch-all returns 500 for framework errors. Keep the actual status. For 400 use `Invalid input` with the field or parameter. Do not include a class name.
- An unknown `sort` in an `@Query` list wraps `PathElementException` in `InvalidDataAccessApiUsageException`. Other causes in this wrapper stay 500. Handle only framework errors here (spec 0002).
- Handle domain errors in the three modules. Extend the abstract `common/web/ModuleExceptionHandler`, which has no annotations (spec 0032). Use `domainError(ex, status, duplicate)` for common `error` labels. Log 4xx at WARN with the message only. Log 500 at ERROR with the stack trace.

| Case | Status or label |
| :--- | :--- |
| Missing object, denied access | 404 `Object not found`, 403 `Forbidden` |
| `IllegalArgumentException` or domain status 400 without a duplicate | 400 `Invalid input` |
| `DuplicateEntityException` | `Duplicate entry` |
| `DataIntegrityViolationException` | 409 `Data conflict` through `DataIntegrityMessages` |
| Other domain status | `Domain error` |
| Other `Exception` | 500 `Internal server error`, `An unexpected error occurred`. Keep the cause in logs only. |

- `common/web/DataIntegrityMessages` explains blocked deletion, missing references, duplicates and missing required fields. Add a readable name for each new table.
- Driver types vary. For native columns use `common/persistence/NativeValues` (`integer`, `longValue`, `decimal`, `bool`, `text`, `uuid`, `instant`, `timestamp`, `intArray`) in each adapter. Do not cast `(Number)` manually.

## Startup and configuration

Update [settings and defaults](../../docs/operations/configuration.md) with `src/main/resources/application.yaml`. Use environment variables for settings. Keep the safety checks for missing values.

- `common/config/AppEnvironment` uses `app.environment` from `APP_ENVIRONMENT` for the application and Liquibase. Default to `production`. Permit `dev` and `test`. Add production checks to `StartupSafetyChecks` and the guide (`decisions/0019.*`). Throw `UnsafeConfigurationException` for unsafe settings. `UnsafeConfigurationFailureAnalyzer` in `META-INF/spring.factories` identifies the setting.
- Immediately before Liquibase, `AdminSeedPasswordCheck` checks `ADMIN_PASSWORD` only if the admin does not exist. `SeedChangeLogCustomizer` sets conditions for existing seed files before validation (`database.md`).
- For `jdbc:postgresql://${POSTGRES_URL}/${POSTGRES_DB}` use `host:port` for `POSTGRES_URL`. Keep `spring.jpa.hibernate.ddl-auto: none`, `open-in-view: true` and SQL logs on.
- Use `classpath:/db.changelog/db.changelog-master.xml`. Get `adminUsername`, `adminPasswordPlain`, `competitorUsername` and `competitorPasswordPlain` from the environment.
- `common/config/OpenApiConfig` registers the API title, server URL (`app.BASE_URL` + `app.BASE_PATH`), security schemes and `ErrorResponse` schema. Add `/login-user` and `/logout` explicitly. Spring Security handles them outside springdoc.
- Enable springdoc only with `API_DOCS_ENABLED=true`. Serve JSON at `API_DOCS_ENDPOINT` (default `/api-docs`) and UI at `/swagger`. Match the exact public schema and `/swagger-config` paths in nginx and `StartupSafetyChecks`.
- `common/config/SchedulingConfig` uses `@EnableScheduling` for daily purge (`app.deleted-data.purge-cron`, spec 0024, `decisions/0027.*`) and `scoring/adapter/in/scheduling/BuiltinAgentReconcileJob`. Run the latter at startup and every `app.builtin-agent.reconcile-interval` (spec 0042).
