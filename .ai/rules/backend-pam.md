---
paths:
  - "app/backend/src/*/java/com/arbitaja/backend/pam/**"
---

# PAM accounts and access

Use `backend-hexagonal.md` for common checks and annotations. See [users, roles and permissions](../../docs/admin/users-roles-permissions.md).

## Permission sources

- `core/application/permission/EffectivePermissions.keysOf(userId, competitionId)` combines global assignments with scopable keys from that competition. If `CompetitionScopePort.isCompetitorIn` applies, remove `CONFLICT_OF_INTEREST_KEYS` (`decisions/0013.*`). Use this calculation for access, escalation, API keys, reviews and sessions. Direct calls to `PermissionRepositoryPort.findEffectivePermissionKeys` bypass this protection.
- CheckAccess and `GET /v2/user/me/session` use only **active** roles through `SessionPermissions.keysOf` (`decisions/0015.*`). For dynamic separation of duties (DSD), include all assignments outside dynamic sets and only selected roles inside them. `PUT /v2/user/me/session/active-roles` sets an `HttpSession` attribute through `SessionRolesPort`. Check selections against current assignments, scopes and inheritance on each request.
- Without dynamic sets or for API keys, all roles are active. The result equals `EffectivePermissions.keysOf`. For escalation and lockout checks, use all authorized roles (`EffectivePermissions`).
- `PermissionPersistenceAdapter.findEffectivePermissionKeys(userId, competitionId)` uses one native query (`user_role → role_permission → permission.key`). Follow `role_hierarchy` recursively to each junior in the assignment scope. Include global grants and applicable competition grants. Keep the result in `EffectivePermissionsRequestCache` for the HTTP request.
- Populate `UserProfileResponse.permissions` from `GetUserUseCase.globalPermissionKeys`. Use one query for each list page (`findGlobalPermissionKeysOfUsers`). Include inherited keys. `admin` has each key.
- `findKeysOfRole` gives direct keys only. For escalation, use `findEffectiveKeysOfRole` globally or `findScopableKeysOfRole` in the competition. The two escalation queries include juniors.

## Roles and assignments

- Before grant checks or assignment changes, call `SeparationOfDuties.lockForAssignment()`. Use the same transaction lock for hierarchy and set changes (`RoleHierarchyRepositoryPort.lockForEdit`). After additions, call `assertAssignmentsAllowed`. After you add juniors, examine users of the senior role and its ancestors. Count inherited roles in each scope for static sets and for dynamic sets with all switches off (`decisions/0045.*`).
- Before a save or deletion, `ManageSodConstraintsService` checks the proposed sets. Leaving the last dynamic set automatically activates a role. For existing conflicts, stop inheritance at the affected juniors in that scope. See [separation of duties](../../docs/admin/users-roles-permissions.md#separation-of-duties).
- `core/application/role/ManageRoleHierarchyService` uses `RoleHierarchyRepositoryPort` for `PUT /v2/roles/{id}/juniors`. Reject self-links (400), cycles and implied pairs (409, `HierarchyException`). Check escalation with the junior's effective keys. Apply removals first. Then check lockout. Audit `ROLE_INHERITANCE_ADDED`/`REMOVED` (`decisions/0014.*`).
- Give roles a unique name, optional description, `is_system` and `assignable_scope`. Do not rename or delete system roles (409). `roleRepository.findDefaultRole()` selects the system role named `Role.DEFAULT_ROLE_NAME` for new users (`decisions/0010.*`).
- Reject deletion of assigned roles, roles with seniors and roles in separation-of-duties sets (409). This protects users of senior roles. `CreateRoleService.deleteRole` checks set membership before deletion. `RolePersistenceAdapter.delete` uses bulk JPQL deletes for `user_role`, `role_permission`, `role_hierarchy` and the role. Do not cascade from loaded entities. Cascades cause `TransientObjectException`.
- Clear `EffectivePermissionsRequestCache` on writes to `user_role`, `role_permission` or `role_hierarchy`. Later checks in the request must see changes.
- Write assignments only through `UserRoleRepositoryPort`. `UserJpaEntity.userRoles` is read-only. Saving a user leaves assignments intact. `UserPersistenceAdapter.delete` removes the user's own assignments.
- `ManageUserRolesService` uses `assign(userId, roleId, competitionId, grantedBy)`. Check `assignable_scope`, competition existence and conflicts of interest (`ScopeException`) before escalation in that competition. Check escalation for removals from other users too. Use `RoleGrants` for `role_permission` changes. It also checks escalation.

## Administration and audit

Use `core/application/access` for all administrative actions. These include assignments, grants and changes to users and roles. `CurrentActor` gets the requester from `CurrentUserPort`. Use `AccessAdministrationRules` (`decisions/0040.*`).

- Require each key the actor grants. Prevent self-assignment.
- After each change, keep at least one user with `ASSIGN_ROLES` and `MANAGE_ROLES` together. Check inside the transaction so a refusal rolls back the change.
- For changes to another account, `assertActorOutranks` requires all global permissions of that user. Before you remove another user's assignment, call `assertActorHolds` with the permissions it grants. Before you create or revoke another user's key, call `assertActorHolds` with all owner permissions in scope.
- Call `AuditTrail.record(AuditEvent.builder()...)` in each action's transaction. Store `username`, `role_name` and `permission_key` as applicable in `details`. IDs have no foreign keys and can refer to deleted rows. Add actions to `AuditAction` and the frontend audit labels. Do not rename constants. Storage uses their names.

## Accounts

- Call `core/application/user/Usernames.assertFree` for signup, creation, approval, rename, agent accounts and each new naming path. Reject names of users or pending signups. Exclude the signup under approval.
- `UpdateUserService` controls edits, resets and deletions. Require session `MANAGE_USERS` and `assertActorOutranks` for other accounts. Always require the old password for your own password change.
- Reject your own email change if an unlinked competitor in a nondeleted competition has your current email (`CompetitionScopePort.findUnlinkedCompetitorWithEmailOf`, 409, `decisions/0039.*`). Audit each email change (`USER_EMAIL_CHANGED`).
- End the other user's sessions after reset, rename or login deactivation. Use `UserSessionsPort` (`SessionRegistryUserSessionsAdapter` with `SessionRegistry` in `SecurityConfig`). Keep the session on self-rename through `adapter/in/security/SessionLoginRefresher`. CheckAccess uses the session username.
- Deletion requires `MANAGE_USERS` even for yourself. Reject deletion of organizers and users who recorded scores (409). Include deleted competitions (`findOrganizedDeletedCompetitions`) and deleted scores. Remove the user's keys. Clear `created_by_user_id` on keys they created for others (`ApiKeyRepositoryPort.deleteKeysOfUser`). For linked competitors, follow `backend-competition.md`.

## Keys and agents

- `core/application/apikey/ApiKeyService` returns `ApiKeySecret` (`arb_` + 32 random bytes) once. Store only its SHA-256 hash. `ApiKeyKind` separates `SCORE` and `AGENT` keys (`decisions/0020.*`). Use `ApiKeySettings` for lifetime, maximum and active key limit. Audit creation and revocation.
- Personal key creation requires owner `RECORD_SCORING_RESULTS`. If the permission is missing, return 403 for personal creation or 409 for creation on behalf of another owner. For another owner, require `MANAGE_API_KEYS` and the escalation check above for creation and revocation.
- Identify registered accounts with `UserRepositoryPort.findAgentOfAccount`. Change them only through their agent. Apply [agent account limits](../../docs/security.md#the-api-keys) to account changes, key creation and authentication.
- Only `core/application/agent/AgentAccountService` creates agent accounts and keys for scoring. First use of a renewed agent key revokes older keys. See `backend-scoring.md` and `decisions/0033.*`.
