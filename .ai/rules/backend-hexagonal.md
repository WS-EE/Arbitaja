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
| `pam` (Permission & Access Management) | users, signups, roles, permissions, personal data, the audit log, personal API keys | `/v2/user`, `/v2/signup`, `/v2/roles`, `/v2/permissions`, `/v2/audit-events`, `/v2/api-keys`, `/v2/user/{me,id}/api-keys`, `/v2/user/me/session`, `/v2/sod-constraints` |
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
    out/security/        gateway adapters that call PAM's CheckAccessUseCase
    util/                web mappers (domain <-> DTO, command builders)
```

ArchUnit tests (`src/architectureTest`, one `HexagonalArchitectureTest` per module) enforce the dependency rules, so breaking them fails `./mvnw test`. `CommonArchitectureTest` also checks that `common` doesn't depend on any module.

- `core.domain` must not depend on application, ports or adapters.
- `core.application` must not depend on adapters.
- `port.in` and `port.out` must not depend on application or adapters.
- `adapter.in` must not depend on `adapter.out` or `port.out`. Controllers only call `port.in` use cases.
- `adapter.out` must not depend on `adapter.in` or `port.in`. The one allowed exception is the `out/security` gateways, which call PAM's `CheckAccessUseCase` (and, in competition, `CompetitorUserLinkUseCase`).
- There must be no cycles between `application`, `port.in` and `port.out`.

## Rules for adding code

- Use constructor injection with Lombok `@RequiredArgsConstructor` and `private final` fields, and log with `@Log4j2`.
- Each module has **its own JPA entities**, even for tables another module also maps. For example, `school` and `personal_data` are mapped in pam, competition and scoring (`ScoringSchoolJpaEntity` …), and scoring has slim `ScoringCompetitionJpaEntity` / `ScoringCompetitorJpaEntity` for lookups. Don't import another module's entities or repositories. Add a slim entity or a port instead (see `decisions/0002.*`).
- Mappers: PAM's web mappers in `adapter/util` use **MapStruct** (`@Mapper`; Lombok-MapStruct binding is configured in the pom). The competition and scoring mappers are hand-written `@Component` classes. Follow the module you're in.
- Request DTOs carry `jakarta.validation` annotations, enforced on `@Valid` bodies (`spring-boot-starter-validation`): a broken body gets 400 `<json_field>: <reason>` from `common/web/RequestErrorHandler`, before the permission aspect runs (so a bad body without permission is 400, not 403). Don't annotate a rule the domain already checks with a documented message (negative points, competition times): the annotation would answer first with a generic message. A new annotation can refuse what the frontend sends, so check the form in a browser. Usernames follow `UpdateUserRequest.USERNAME_PATTERN` on signup and edit alike. Responses are records, and generic acks use the module's `GeneralMessageResponse`.
- Controllers carry springdoc `@Operation` (and `@Parameters` for headers like `X-API-KEY`), because the frontend's TypeScript types are generated from this OpenAPI output. Name DTO classes deliberately: the frontend refers to schemas by class name (`components['schemas']['CompetitionResponse']`).
- List endpoints are paged: `@RequestParam(defaultValue = "") String search` plus `@PageableDefault(size = 20, sort = "...") Pageable`, returning `PagedResponse.from(page)`. Results are sorted by id where there is no natural sort key.
- Throw the module's domain exceptions from `core`. The module's exception handler turns them into `{"error": ..., "message": ...}` JSON: not found → 404, duplicate → 409, `ForbiddenException` → 403, `DomainException` → its status, `IllegalArgumentException` → 400, NPE → 400 in PAM only (competition and scoring have no NPE handler, so it becomes 500), a `DataIntegrityViolationException` (a database constraint) → 409 with a readable message from `common/web/DataIntegrityMessages` (e.g. "…because recorded scores still refer to it"), anything else → 500 "An unexpected error occurred" with the real cause only in the logs. Spring MVC's own request errors (bad JSON, a wrongly typed or missing parameter, an unknown `sort`, 404/405/415) never reach the module handlers: `common/web/RequestErrorHandler` answers them first (see backend-common.md).
- Deletes check what depends on the row first and throw the module's `EntityInUseException` (409) with a message saying what blocks it. The full list of refused deletes and their messages is in `docs/admin/deleting-things.md`; keep it in step. Every foreign key in the schema is "no action", so a delete that skips the check fails in the database. The constraint handler is only a fallback. Never cascade-delete scoring history (see `decisions/0003.*`).
- Use cases that read the time take an injected `java.time.Clock` (the bean is `common/config/ClockConfig`), so tests can fix the time.

## Permissions (hex)

- `pam.core.domain.enums.PermissionCode` is the master list of permission keys. `ScoringPermissionCode` and `CompetitionPermissionCode` are module-local copies, and the gateway adapters convert them with `PermissionCode.valueOf(name())`, so **the names must match exactly**.
- A permission is one operation on one object type, keyed `OPERATION_OBJECT` (spec `0005.*`, `decisions/0011.*`). Permissions are defined by the code: `PermissionCode` plus a Liquibase changeset. There is no API to create or edit them.
- **Every check goes through CheckAccess** (`pam/core/port/in/permission/CheckAccessUseCase`, `CheckAccessService`): `checkAccess(username, keys[], competitionId)` allows only if the user's effective permissions in that scope contain **every** key ("all of", never "any of"). `competitionId` is `null` for global objects. The modules reach it through their `out/security` gateways (`assertUserHasPermissions(username, keys, competitionId)`).
- **Effective permissions in a scope** come from `core/application/permission/EffectivePermissions.keysOf(userId, competitionId)`: global assignments, plus the scopable keys of assignments in that competition, minus `CONFLICT_OF_INTEREST_KEYS` when the user competes there (`CompetitionScopePort.isCompetitorIn`). Anything in PAM that asks "what may this user do" (CheckAccess, the escalation rule, API keys, the review endpoints, `GET /v2/user/me/session`) uses it; never call `PermissionRepositoryPort.findEffectivePermissionKeys` directly, or the conflict-of-interest rule is skipped (see `decisions/0013.*`).
- **Sessions and DSD:** CheckAccess and `GET /v2/user/me/session` use `SessionPermissions.keysOf`, which starts only from the session's **active** roles: every assigned role outside a dynamic separation-of-duties set, plus the dynamic-set roles the session switched on (`SessionRolesPort`, an `HttpSession` attribute, set by `PUT /v2/user/me/session/active-roles`). With no dynamic sets, or for an API-key request, every role is active and it equals `EffectivePermissions.keysOf`. Administrative rules (escalation) keep using `EffectivePermissions` (authorized roles). See `decisions/0015.*`.
- **SSD** (`core/application/sod/SeparationOfDuties`): `ManageUserRolesService` (after additions) and `ManageRoleHierarchyService` (after new juniors) call `assertStaticSetsHold…` inside their transaction, like the lock-out rule; sets count per scope with inheritance. Any new function that adds assignments or inheritance must call it too. Sets are managed by `ManageSodConstraintsService` (`/v2/sod-constraints`); a role in a set can't be deleted (409).
- **Competition-scoped endpoints** name the path variable that holds the competition: `@RequiresCompetitionPermission(value = MANAGE_COMPETITIONS, competitionParam = "id")` (also on `@RequiresScoringPermission`). The aspect reads it with `common/web/RequestPathVariables.integer(name)`. Without `competitionParam` the check is global. Scope rules for admins are in `docs/admin/users-roles-permissions.md#roles-in-one-competition`.
- Endpoints declare what they need, e.g. `@RequiresPermission(VIEW_USERS)`, `@RequiresScoringPermission(ScoringPermissionCode.VIEW_SCORING_RESULTS)`. Each aspect throws the module's `AuthenticationRequiredException` (401) when there is no authentication (a public path without a session), and `ForbiddenException` (403) when CheckAccess refuses. Each endpoint should need one key; several only when it reads several object types.
- What each key allows, and which seeded role has it, is in `docs/admin/users-roles-permissions.md`. Update that table when you add a key or change an endpoint's annotation.
- `PermissionPersistenceAdapter.findEffectivePermissionKeys(userId, competitionId)` runs one native query (**user_role → role_permission → permission.key**, global assignments plus the scopable keys of assignments in that competition, each followed recursively down `role_hierarchy` to every junior in the scope of the assignment) and keeps the result for the rest of the HTTP request (`EffectivePermissionsRequestCache`). Profile responses (`UserProfileResponse.permissions`) carry the global keys from `GetUserUseCase.globalPermissionKeys`, one query for a list page (`findGlobalPermissionKeysOfUsers`); don't compute them from the roles' own keys. No key is a superuser: the admin role works because it holds every key. A role's own keys are `findKeysOfRole`; what an assignment of it gives, juniors included, is `findEffectiveKeysOfRole` / `findScopableKeysOfRole`: use the latter for escalation checks.
- **Role hierarchy** (`core/application/role/ManageRoleHierarchyService`, `RoleHierarchyRepositoryPort`): `PUT /v2/roles/{id}/juniors` refuses self-links (400), cycles and implied pairs (409, `HierarchyException`), runs the escalation rule with the junior's effective keys, applies removals first and the lock-out rule after them, and audits `ROLE_INHERITANCE_ADDED`/`REMOVED`. Writes clear `EffectivePermissionsRequestCache`. A role with seniors can't be deleted (409), so a delete never silently takes rights from the seniors' users.
- **To add a permission:** add it to `PermissionCode` (and to the module enum if there is one), then add a Liquibase changeset in `db.changelog/migration/` that inserts the `permission` row (`key`, `name`, `operation`, `object_type`, `scopable`, `description`) and the `role_permission` rows for the roles that should have it. Also guard the frontend route or button with the same key.
- Roles have a unique name, an optional description, `is_system` and `assignable_scope`. A system role can't be renamed or deleted (409); the default role for new users is `roleRepository.findDefaultRole()`, the system role named `Role.DEFAULT_ROLE_NAME` (`decisions/0010.*`). A role still assigned to users can't be deleted (409). Otherwise `RolePersistenceAdapter.delete` removes its `role_permission` and `role_hierarchy` rows and the role with bulk JPQL deletes; deleting the loaded entity through its cascades fails with a `TransientObjectException`. The role entities carry no cascades for the same reason.
- Deleting a user refuses (409) while they organize a competition or have added scoring history. It deletes the user's API keys and clears `created_by_user_id` on keys they made for others (`ApiKeyRepositoryPort.deleteKeysOfUser`).
- **API keys** (`core/application/apikey/ApiKeyService`): the secret (`ApiKeySecret`, `arb_` + 32 random bytes) is returned once and only its SHA-256 hash is stored. Creating a key needs the owner to hold `RECORD_SCORING_RESULTS` (own key: 403, someone else's: 409) and, for someone else's key, `MANAGE_API_KEYS` plus the escalation check. The lifetime, maximum and active-key limit come from `ApiKeySettings`; creating and revoking are audited.
- **Administrative functions** (assigning roles, granting permissions, creating, changing and deleting roles and users) go through `core/application/access`: `CurrentActor` (who makes the request, from `CurrentUserPort`), and `AccessAdministrationRules` (no escalation: the actor must hold every key they give; no self-assignment; no lock-out: someone keeps `ASSIGN_ROLES` and `MANAGE_ROLES`, checked after the change inside its transaction so a refusal rolls it back; no takeover: `assertActorOutranks` before changing another user's account, see `decisions/0016.*`). `UpdateUserService` decides who may edit, reset or delete whom (not the controller): someone else's account needs `MANAGE_USERS` from the session and `assertActorOutranks`; your own password always needs the old one. Resets, renames and login turned off for someone else end their sessions through `UserSessionsPort` (`SessionRegistryUserSessionsAdapter`, over the `SessionRegistry` in `SecurityConfig`); a self-rename keeps the session via `adapter/in/security/SessionLoginRefresher`, because CheckAccess looks users up by the session's username. Use them in any new administrative function. What the rules mean for admins is in `docs/admin/users-roles-permissions.md`.
- **Audit:** every administrative function calls `AuditTrail.record(AuditEvent.builder()...)` in its own transaction. Put the names involved (`username`, `role_name`, `permission_key`) in `details`, because the ids have no foreign keys and may point at deleted rows. Add new actions to the `AuditAction` enum (stored by name: never rename a constant) and to the frontend audit page's label list.
- Writes to `user_role`, `role_permission` and `role_hierarchy` clear `EffectivePermissionsRequestCache`, so a check later in the same request sees the change. Assignments are written **only** through `UserRoleRepositoryPort` (`UserJpaEntity.userRoles` is read-only, so saving a user never touches them, and `UserPersistenceAdapter.delete` deletes the user's own): `assign(userId, roleId, competitionId, grantedBy)` from `ManageUserRolesService`, which checks the role's `assignable_scope`, the competition's existence and the conflict of interest (`ScopeException`) before the escalation rule runs in that competition; `role_permission` changes go through `RoleGrants`, which also runs the escalation check.
- There is no "is admin" check. The dashboard asks CheckAccess for `VIEW_UNPUBLISHED_RESULTS` in the competition to decide whether to show the full history and unpublished results.

## Scoring module behaviour

- `POST /v2/scoring/history` (body `AddScoringHistoryRequest`) takes only a personal API key (see backend-common.md); the controller turns the `ApiKeyAuthenticationToken` into the command's `recordedByUserId`/`recordedByUsername`/`competitionLimit`. `RecordScoringHistoryService` first refuses (403) a key limited to another competition and a user without `RECORD_SCORING_RESULTS` in the competition, then checks that the competition exists, the criterion exists and is linked to the competition (`CompetitionScoringCriterionRepositoryPort.isLinked`, 404), 0 ≤ points ≤ `totalPoints` (negative points are refused even without a total), the competitor exists and is enrolled, and the competition is active at `Instant.now(clock)`. It then appends a history row with `added_by_user_id` and returns 201.
- A criterion's **current score is its latest history row**, not a sum. Only criteria linked to the competition count: the running-total query joins `competition_scoring_criteria`, like the per-criterion table, so the two totals always agree (spec 0017). Unlinking a scored criterion is allowed; its rows stay and count again if relinked.
- `PUT /v2/scoring/criteria/{id}` refuses (409) a `total_points` below the criterion's highest current score in any competition (`findHighestCurrentScore`).
- The dashboard read paths avoid an N+1 pattern with three single queries on `ScoringHistoryJpaRepository` (`findHistoryForCompetition`, `findLatestPerCompetitorAndCriterion`, `findLatestPerCriterionForCompetitor`) that return record projections. A DB index (`add-scoring-history-dashboard-index` changeset) supports them.
- `GET .../competition/{id}/history` (public, no permission annotation): history is cut off at `end_time` for viewers with `VIEW_UNPUBLISHED_RESULTS` and at `score_showtime` for everyone else (falling back to `end_time` if it is null). `publish_scores` is **not** checked here. The running total is computed in Java in a single pass. A floating-point inaccuracy in that total was fixed, so read the existing logic before changing it.
- `GET .../criteria` and `.../criteria/competitor/{id}` require `VIEW_SCORING_RESULTS`, and `assertViewerCanSeeScores` rejects viewers without `VIEW_UNPUBLISHED_RESULTS` with 403 until `publish_scores` is true. Each criterion's `recorded_by` (the username behind `added_by_user_id`, joined in the two latest-per-criterion queries) is filled only for viewers with `VIEW_UNPUBLISHED_RESULTS`, and is `null` for everyone else.
- `DELETE /v2/scoring/criteria/{id}` refuses (409) if the criterion has scoring history; otherwise it removes its competition links and the criterion.
- Competitor display names follow `PublicDisplayNameType` (full name, school name or alias). Names aren't unique, so dashboard entries carry `competitor_id` (see `decisions/0007.*`).

## Competition module behaviour

- `ManageCompetitionService` create and update call `Competition.validateTimes()` (start and end required, end after start, `score_showtime` empty or within start … end; 400 `ValidationException`). Any new way to save a competition's times calls it too; the admin form repeats the check with the same messages.
- **Competitors and users** are the same person when they share a `personal_data` row; the conflict-of-interest rule depends on it (`decisions/0017.*`). `ManageCompetitorService` refuses a user's email on an unlinked competitor (409) and checks every link (`link_to_user`, or a `personal_data_id` owned by a user) and every name, email or school change of a user's personal data through `CompetitorUserLinkGatewayPort` → `PamCompetitorUserLinkGatewayAdapter` → PAM's `CompetitorUserLinkUseCase` (refusal reasons come back as strings, so the competition module throws its own 403). `CompetitorPersistenceAdapter` writes only the fields the service passes. Any new way to create or relink competitors goes through these checks.
- `DELETE /v2/competitor/{id}` removes the competitor, its `competitor_competition` rows and its `scoring_groups_structure` rows. It throws `EntityInUseException` (409) if any `scoring_history` exists for the competitor, so recorded scores are never deleted along with it.
- `DELETE /v2/competition/{id}` refuses (409) if the competition has scoring history, role assignments or active API keys limited to it; otherwise it removes its competitor memberships (entity orphan cascade), `competition_scoring_criteria` links and dead API keys, then the competition.
- `DELETE /v2/schools/{id}` refuses (409) while any `personal_data` row (competitor, user or signup) belongs to the school.
- Competition responses are public, so `CompetitionControllerV2` builds a `CompetitionWebMapper.Viewer` from CheckAccess: `full_name`/`alias` of competitors need `VIEW_COMPETITORS`, the organizer's `username` needs `VIEW_USERS`; everyone gets `display_name`. Any new endpoint returning `CompetitionResponse` passes the viewer too. The display-name rule exists twice (`CompetitionCompetitor.displayName`, `ScoringCompetitor.resolvedDisplayName`); change both together. The competition copy treats an unknown type as alias; scoring's throws.
- `GET /v2/competition/competitor/{competitorId}` lists the competitions a competitor is in, newest first. It returns 404 if the competitor doesn't exist.
