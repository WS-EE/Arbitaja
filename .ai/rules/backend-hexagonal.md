---
paths:
  - "app/backend/src/main/java/com/arbitaja/backend/**"
  - "app/backend/src/unitTest/**"
  - "app/backend/src/integrationTest/**"
  - "app/backend/src/e2eTest/**"
  - "app/backend/src/architectureTest/**"
---

# Backend — hexagonal modules (`com.arbitaja.backend`)

The backend has three modules and one shared package.

| Module | Covers | Base paths |
| :--- | :--- | :--- |
| `pam` (Permission & Access Management) | users, signups, roles, permissions, personal data, the audit log, personal API keys | `/v2/user`, `/v2/signup`, `/v2/roles`, `/v2/permissions`, `/v2/audit-events`, `/v2/api-keys`, `/v2/user/{me,id}/api-keys`, `/v2/user/me/session`, `/v2/sod-constraints` |
| `competition` | competitions (archive, soft delete, restore, the daily purge), competitors, schools, competition membership | `/v2/competition`, `/v2/competitor`, `/v2/schools` |
| `scoring` | scoring criteria, scoring history (corrections, deletes), dashboards, checks, scoring agents and holds, the Server Built-in Agent | `/v2/scoring/criteria`, `/v2/scoring/history`, `/v2/scoring/dashboard`, `/v2/scoring/agent`, `/v2/scoring/builtin-agent`, `/v2/scoring/competition/{competitionId}/…` |
| `common` | `PagedResponse<T>`, `SecurityConfig`, `/health`, `ErrorResponse`, OpenAPI config (see backend-common.md) | `/health` |

`competition/README.md` and `scoring/README.md` list endpoints. Read and update the applicable [admin guides](../../docs/README.md#pages) on permissions, deletion and competitions. For applicable changes, read the [score API](../../docs/app/add_history.md) and [agent API](../../docs/app/scoring-agents.md) contracts. Update the two contracts.

## Package layout (the same in every module)

```text
<module>/
  core/
    domain/model/        plain domain objects (Lombok @Getter/@Builder), may hold logic (e.g. ScoringCompetition.isActiveAt)
    domain/enums/        permission code enums for the module
    domain/exception/    DomainException (carries an HTTP status), EntityNotFoundException, ForbiddenException, ...
    port/in/<area>/      use-case interfaces (GetXUseCase, ManageXUseCase); commands are nested @Builder classes inside them
    port/out/<area>/     repository/lookup/gateway ports (XRepositoryPort, XLookupPort, XPermissionGatewayPort)
    application/<area>/  @Service use-case implementations (GetXService, ManageXService, CheckXPermissionService)
  adapter/
    in/web/<area>/       XControllerV2 + dto/request, dto/response (records)
    in/web/annotations/  @RequiresPermission / @RequiresCompetitionPermission / @RequiresScoringPermission
    in/web/aop/          the aspect that enforces those annotations
    in/web/XExceptionHandler.java   module-scoped @RestControllerAdvice(basePackages = ...)
    out/persistence/     XPersistenceAdapter implementing port/out; entity/ (*JpaEntity), repository/ (*JpaRepository),
                         mapper/ (domain <-> JPA), projection/ (record projections for read queries)
    out/security/        gateway adapters that call PAM's CheckAccessUseCase
    util/                web mappers (domain <-> DTO, command builders)
```

Run `./mvnw test`. ArchUnit checks these rules in `src/architectureTest` (one `HexagonalArchitectureTest` for each module). `CommonArchitectureTest` prevents dependencies from `common` to modules.

| Package | Prohibited dependencies |
| :--- | :--- |
| `core.domain` | Application, ports, adapters |
| `core.application` | Adapters |
| `port.in` and `port.out` | Application, adapters |
| `adapter.in` | `adapter.out` and `port.out`. Controllers call only `port.in` use cases. |
| `adapter.out` | `adapter.in` and the same module's `port.in` |

Prevent cycles between `application`, `port.in` and `port.out`. Only gateway adapters can call another module's `port.in`.

- `out/security` calls PAM's `CheckAccessUseCase`, audit ports, `CompetitorUserLinkUseCase` or the port for `AgentAccountService`.
- Competition uses `out/purge` for scoring and PAM purge ports. Its `out/scoring` calls `MaintainBuiltinAgentUseCase` in scoring.
- Scoring's `out/files` writes files for the built-in agent. It calls no module.

## Changes to code

- Use constructor injection with Lombok `@RequiredArgsConstructor` and `private final` fields. Log with `@Log4j2`.
- Each module maps its own JPA entities, even for shared tables (`decisions/0002.*`). Do not import entities or repositories from another module. Add a small entity or port. All three modules map `school` and `personal_data` (for example, `ScoringSchoolJpaEntity`). Scoring uses `ScoringCompetitionJpaEntity` and `ScoringCompetitorJpaEntity` for lookups.
- Use MapStruct (`@Mapper`) in PAM's `adapter/util`. The pom includes Lombok-MapStruct binding. Use manual `@Component` mappers in competition and scoring.
- Inject `java.time.Clock` (`common/config/ClockConfig`) into use cases and adapters that read time. Tests can set the time. Pass time to domain factories (`Role.createNew(name, now)`). In `src/main`, do not use `System.currentTimeMillis()` or `Instant.now()` without a clock.

## Requests and responses

- Annotate request DTOs with `jakarta.validation`. Use `@Valid` on bodies (`spring-boot-starter-validation`). Before the permission aspect runs, `common/web/RequestErrorHandler` returns 400 `<json_field>: <reason>` for invalid input. This includes users without permission (400 before 403).
- Do not duplicate domain checks with annotations for negative points, competition times or other checks with documented messages. The annotation replaces the message with a generic error. After you add an annotation, examine the form in a browser. It can reject frontend input.
- Use `UpdateUserRequest.USERNAME_PATTERN` for signup and edits. Use records for responses and the module's `GeneralMessageResponse` for acknowledgments.
- Log the username or ID only for a request or command with a secret. Do not log the full object. Override `toString` in secret records (`ChangePasswordRequest`, `UserCredentials`, agent and API key records). Exclude secret fields from Lombok `@ToString` (`SignupRequest.password`).
- Add springdoc `@Operation` to controllers. Use `@Parameters` for headers such as `X-API-KEY`. Frontend TypeScript types come from OpenAPI. Keep DTO names stable (`components['schemas']['CompetitionResponse']`).
- For lists, use `@RequestParam(defaultValue = "") String search` and `@PageableDefault(size = 20, sort = "...") Pageable`. Return `PagedResponse.from(page)`. Sort by ID if there is no natural key.

Throw module domain exceptions from `core`. Extend `common/web/ModuleExceptionHandler` for `ErrorResponse` JSON with common labels. Spring MVC errors go first to `common/web/RequestErrorHandler` (bad JSON, missing or incorrect parameters, unknown `sort`, 404/405/415). See `backend-common.md`.

| Module error | Response |
| :--- | :--- |
| Missing object / duplicate | 404 / 409 |
| `ForbiddenException` / `DomainException` | 403 / exception status |
| `IllegalArgumentException` | 400 |
| NPE | PAM returns 400 `A required field is missing`. Keep Java's message with internal class names in the logs only. Competition and scoring have no NPE handler (500). |
| `DataIntegrityViolationException` | 409 with a message from `common/web/DataIntegrityMessages`, for example "…because recorded scores still refer to it" |
| Other | 500 "An unexpected error occurred". Keep the actual cause in the logs only. |

## Deletion

Check dependencies before deletion. If they prevent deletion, throw the module's `EntityInUseException` (409) with the cause. Update [deletion messages](../../docs/admin/deleting-things.md). Foreign keys use "no action". Use the database constraint handler only as a fallback.

Count `scoring_history_deleted` too (`UNION ALL` in `CheckSetupPersistenceAdapter`). This table has no foreign keys, but a missing reference prevents restoration. Do not cascade score deletion. Follow spec 0024 for append-only corrections and the publication lock. Archive competitions with scores before deletion. Permit restoration until purge (`decisions/0024.*`, `decisions/0027.*`).

## Permissions

- Match `ScoringPermissionCode` and `CompetitionPermissionCode` to `pam.core.domain.enums.PermissionCode` exactly. Gateways use `PermissionCode.valueOf(name())`.
- Use one `OPERATION_OBJECT` key for each operation and object type (spec `0005.*`, `decisions/0011.*`). Only code and Liquibase define permissions. There is no write API.
- Always call `CheckAccessService` through `pam/core/port/in/permission/CheckAccessUseCase`. Use `checkAccess(username, keys[], competitionId)` or the module's `out/security` gateway (`assertUserHasPermissions(username, keys, competitionId)`). Require **all** keys in scope. Set `competitionId` to `null` for global objects.
- Use `@RequiresPermission(VIEW_USERS)` or a module annotation such as `@RequiresScoringPermission(ScoringPermissionCode.VIEW_SCORING_RESULTS)`. Require one key unless the endpoint reads several object types. Without authentication, the aspect throws `AuthenticationRequiredException` (401). This also applies to public paths. Refusal gives `ForbiddenException` (403).
- Name the competition path variable in `@RequiresCompetitionPermission(value = MANAGE_COMPETITIONS, competitionParam = "id")` or `@RequiresScoringPermission`. The aspect reads `common/web/RequestPathVariables.integer(name)`. Without `competitionParam` the check is global. See [scope](../../docs/admin/users-roles-permissions.md#roles-in-one-competition).
- Use active session roles for access. Use authorized roles for escalation and lockout checks. Apply scope and conflict exclusions. Do not call `PermissionRepositoryPort.findEffectivePermissionKeys` directly. No key grants superuser access. Do not check "is admin".
- For a new key, update `PermissionCode` and the applicable module enum. Add a Liquibase changeset under `db.changelog/migration/`. Insert `permission` (`key`, `name`, `operation`, `object_type`, `scopable`, `description`) and the applicable `role_permission` rows. Guard the frontend route or button with the same key. Update the [key and role table](../../docs/admin/users-roles-permissions.md) for new keys or changed annotations.

## Changes across modules

Read each affected module rule. Do this for tests, gateways and shared tables too.

- `backend-pam.md` covers access, roles, keys, audit and user or agent accounts.
- `backend-competition.md` covers links, memberships, times, locks, archive, deletion and purge. All ordinary competition lookups must exclude `deleted_at` rows. This also applies to PAM and scoring.
- `backend-scoring.md` covers scores, criteria, dashboards, checks, agents, holds, publication and locks.
- For changes to the schema or shared mappings, read `database.md` and `database-model.md`. Check each module that maps the table.
