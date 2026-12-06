---
paths:
  - "app/backend/src/main/java/com/arbitaja/backend/**"
  - "app/backend/src/unitTest/**"
  - "app/backend/src/integrationTest/**"
  - "app/backend/src/e2eTest/**"
  - "app/backend/src/architectureTest/**"
  - "docs/admin/**"
  - "docs/app/**"
---

# Backend — hexagonal modules (`com.arbitaja.backend`)

Three bounded modules plus a shared package:

| Module | Covers | Base paths |
| :--- | :--- | :--- |
| `pam` (Permission & Access Management) | users, signups, roles, permissions, personal data | `/v2/user`, `/v2/signup`, `/v2/roles`, `/v2/permissions` |
| `competition` | competitions, competitors, schools, competition membership | `/v2/competition`, `/v2/competitor`, `/v2/schools` |
| `scoring` | scoring criteria, scoring history, dashboards | `/v2/scoring/criteria`, `/v2/scoring/history`, `/v2/scoring/dashboard` |
| `common` | `PagedResponse<T>`, `SecurityConfig`, `/health`, `ErrorResponse`, OpenAPI config (see backend-common.md) | `/health` |

`competition/README.md` and `scoring/README.md` list each module's endpoints. User-facing behaviour of this area is in `docs/admin/` (permissions, deletes, competitions) and `docs/app/add_history.md` (the scoring API, a public contract); read and update them with changes here.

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
    out/security/        gateway adapters that call PAM's CheckPermissionUseCase
    util/                web mappers (domain <-> DTO, command builders)
```

ArchUnit tests (`src/architectureTest`, one `HexagonalArchitectureTest` per module) enforce the dependency rules, so breaking them fails `./mvnw test`. `CommonArchitectureTest` also checks that `common` doesn't depend on any module.

- `core.domain` must not depend on application, ports or adapters.
- `core.application` must not depend on adapters.
- `port.in` and `port.out` must not depend on application or adapters.
- `adapter.in` must not depend on `adapter.out` or `port.out`. Controllers only call `port.in` use cases.
- `adapter.out` must not depend on `adapter.in` or `port.in`. The one allowed exception is the `out/security` gateways, which call PAM's `CheckPermissionUseCase`.
- There must be no cycles between `application`, `port.in` and `port.out`.

## Rules for adding code

- Use constructor injection with Lombok `@RequiredArgsConstructor` and `private final` fields, and log with `@Log4j2`.
- Each module has **its own JPA entities**, even for tables another module also maps. For example, `school` and `personal_data` are mapped in pam, competition and scoring (`ScoringSchoolJpaEntity` …), and scoring has slim `ScoringCompetitionJpaEntity` / `ScoringCompetitorJpaEntity` for lookups. Don't import another module's entities or repositories. Add a slim entity or a port instead (see `decisions/0002.*`).
- Mappers: PAM's web mappers in `adapter/util` use **MapStruct** (`@Mapper`; Lombok-MapStruct binding is configured in the pom). The competition and scoring mappers are hand-written `@Component` classes. Follow the module you're in.
- Request DTOs carry `jakarta.validation` annotations (`@Valid`, `@NotNull`), but **they are not enforced**: `spring-boot-starter-validation` is not on the classpath, so a missing field reaches Lombok `@NonNull` and throws an NPE (spec `specs/0002.*`). Responses are records, and generic acks use the module's `GeneralMessageResponse`.
- Controllers carry springdoc `@Operation` (and `@Parameters` for headers like `X-API-KEY`), because the frontend's TypeScript types are generated from this OpenAPI output. Name DTO classes deliberately: the frontend refers to schemas by class name (`components['schemas']['CompetitionResponse']`).
- List endpoints are paged: `@RequestParam(defaultValue = "") String search` plus `@PageableDefault(size = 20, sort = "...") Pageable`, returning `PagedResponse.from(page)`. Results are sorted by id where there is no natural sort key.
- Throw the module's domain exceptions from `core`. The module's exception handler turns them into `{"error": ..., "message": ...}` JSON: not found → 404, duplicate → 409, `ForbiddenException` → 403, `DomainException` → its status, `IllegalArgumentException` → 400, NPE → 400 in PAM only (competition and scoring have no NPE handler, so it becomes 500), a `DataIntegrityViolationException` (a database constraint) → 409 with a readable message from `common/web/DataIntegrityMessages` (e.g. "…because recorded scores still refer to it"), anything else → 500 "An unexpected error occurred" with the real cause only in the logs.
- Deletes check what depends on the row first and throw the module's `EntityInUseException` (409) with a message saying what blocks it. The full list of refused deletes and their messages is in `docs/admin/deleting-things.md`; keep it in step. Every foreign key in the schema is "no action", so a delete that skips the check fails in the database. The constraint handler is only a fallback. Never cascade-delete scoring history (see `decisions/0003.*`).
- Use cases that read the time take an injected `java.time.Clock` (scoring defines a `Clock` bean in `ScoringApplicationConfig`), so tests can fix the time.

## Permissions (hex)

- `pam.core.domain.enums.PermissionCode` is the master list of permission keys. `ScoringPermissionCode` and `CompetitionPermissionCode` are module-local copies, and the gateway adapters convert them with `PermissionCode.valueOf(name())`, so **the names must match exactly**.
- Endpoints declare what they need, e.g. `@RequiresPermission(VIEW_USERS)`, `@RequiresScoringPermission(ScoringPermissionCode.VIEW_SCORING_DASHBOARD)`. The aspect looks up the current user (`SecurityContextHolder`) and throws `ForbiddenException` unless they hold **every** listed key (`PermissionPersistenceAdapter.userHasPermissions` uses `allMatch`). On a public path with no session, only the scoring aspect checks for a `null` authentication; the PAM and competition aspects throw an NPE (spec `specs/0002.*`).
- What each key allows, and which seeded role has it, is in `docs/admin/users-roles-permissions.md`. Update that table when you add a key or change an endpoint's annotation.
- `PermissionPersistenceAdapter.userHasPermissions` compares `permission.key` against the enum names, following **user_role → role_permissions directly**. It does *not* follow `role_relation` inheritance, and `ADMIN` is not a superuser. The admin role works because the seed data grants it each permission explicitly.
- **To add a permission:** add it to `PermissionCode` (and to the module enum if there is one), then add a Liquibase changeset that inserts the `permission` row (`key`, `name`, …) and the `role_permissions` rows for the roles that should have it. Also guard the frontend route or button with the same key.
- Deleting a role refuses (409) for the default role `user` (`Role.DEFAULT_ROLE_NAME`, given to every new user) and for roles still assigned to users. Otherwise `RolePersistenceAdapter.delete` removes its `role_permissions` and `role_relation` rows and the role with bulk JPQL deletes; deleting the loaded entity through its cascades fails with a `TransientObjectException` (see `decisions/0010.*`, which supersedes `0004.*`). Until spec `0005.*` phase 1 adds `role.is_system`, the protected role is found by name.
- Deleting a user refuses (409) while they organize a competition or have added scoring history.
- "Is admin" checks (e.g. the dashboard deciding whether to show full history) call `userIsAdmin`, which checks for the `ADMIN` permission key.

## Scoring module behaviour

- `POST /v2/scoring/history` (body `AddScoringHistoryRequest`) is a public path but is protected by the `X-API-KEY` header through `scoring/adapter/in/web/security/ApiKeyFilter`. `RecordScoringHistoryService` checks that the competition exists, the criterion exists, 0 ≤ points ≤ `totalPoints`, the competitor exists and is enrolled, and the competition is active at `Instant.now(clock)`. It then appends a history row and returns 201.
- A criterion's **current score is its latest history row**, not a sum.
- The dashboard read paths avoid an N+1 pattern with three single queries on `ScoringHistoryJpaRepository` (`findHistoryForCompetition`, `findLatestPerCompetitorAndCriterion`, `findLatestPerCriterionForCompetitor`) that return record projections. A DB index (`add-scoring-history-dashboard-index` changeset) supports them.
- `GET .../competition/{id}/history` (public, no permission annotation): history is cut off at `end_time` for admins and at `score_showtime` for everyone else (falling back to `end_time` if it is null). `publish_scores` is **not** checked here. The running total is computed in Java in a single pass. A floating-point inaccuracy in that total was fixed, so read the existing logic before changing it.
- `GET .../criteria` and `.../criteria/competitor/{id}` require `VIEW_SCORING_DASHBOARD`, and `assertViewerCanSeeScores` rejects non-admins with 403 until `publish_scores` is true.
- `DELETE /v2/scoring/criteria/{id}` refuses (409) if the criterion has scoring history; otherwise it removes its competition links and the criterion.
- Competitor display names follow `PublicDisplayNameType` (full name, school name or alias). Names aren't unique, so dashboard entries carry `competitor_id` (see `decisions/0007.*`).

## Competition module behaviour

- `DELETE /v2/competitor/{id}` removes the competitor, its `competitor_competition` rows and its `scoring_groups_structure` rows. It throws `EntityInUseException` (409) if any `scoring_history` exists for the competitor, so recorded scores are never deleted along with it.
- `DELETE /v2/competition/{id}` refuses (409) if the competition has scoring history; otherwise it removes its competitor memberships (entity orphan cascade) and `competition_scoring_criteria` links, then the competition.
- `DELETE /v2/schools/{id}` refuses (409) while any `personal_data` row (competitor, user or signup) belongs to the school.
- `GET /v2/competition/competitor/{competitorId}` lists the competitions a competitor is in, newest first. It returns 404 if the competitor doesn't exist.
