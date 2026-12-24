# Users, roles and permissions

Audience: admins and developers who add endpoints · Describes: `pam/core/domain/enums/PermissionCode.java`, `CheckAccessService`, the `@Requires*Permission` annotations on the `*ControllerV2` classes, `PermissionPersistenceAdapter`, `AccessAdministrationRules`, `AuditTrail`, `ReviewAccessService`, `ApiKeyService`, `AgentAccountService`, `EffectivePermissions`, `ManageUserRolesService`, `GetUserService`, `CreateUserService`, `UpdateUserService`, `Passwords`, `userProfile.vue`, `roleSwitcher.vue`, `GetSessionService`, `ManageRoleHierarchyService`, `SeparationOfDuties`, `ManageSodConstraintsService`, `SessionPermissions`, `db.changelog/migration/0005-*.xml`, `0024-score-history-and-archiving.xml`, `0023-scoring-agents.xml`, `0030-agent-routing-and-competition-admin.xml`, `0042-built-in-agent.xml`, `AuditAction`, `app/frontend/src/router/index.ts` · Checked against code: 2026-12-24

Arbitaja uses the NIST model for role-based access control (RBAC, ANSI/INCITS 359-2012). Spec `.ai/specs/0005.*` describes the model and implementation phases.

## Signups and users

| Action | Requirements |
| :--- | :--- |
| Request an account | Anyone can enter a username, full name, email and password on `/login/2`. |
| Review requests | Under **Admin → People → Signup approvals**, select a school for approval or decline the request (`APPROVE_SIGNUPS`). |
| Create an account directly | Use **Admin → People → Users** (`POST /v2/user/admin-create`, `MANAGE_USERS`). Separate endpoint `POST /v2/user/create` requires `APPROVE_SIGNUPS`. Supply a full name and email for each account. This includes script accounts. |
| Edit your profile | The profile shows your school. Only `VIEW_SCHOOLS` permits school selection. Without it, the page skips the school list and keeps the current school. |
| Change your email | A [conflict with an unlinked competitor](#conflict-of-interest) blocks your email change (409). The audit log records each email change. |
| Change another account | Follow the [admin rules](#rules-for-administrators). A password reset, username change or login deactivation ends that user's sessions. Your own username change keeps your session open. |

New users receive `user` automatically. Usernames are case-sensitive and permit only A-Z, a-z, digits, `.`, `_` and `-`. Accounts and pending signups reserve names. Signup, creation, approval (original or changed name), renaming and agent registration reject duplicate names with HTTP 409. The message is `User with username already exists: <name>`.

Use a minimum of 8 characters for signup, account creation, password changes and resets. Existing passwords remain valid. To change your password, enter the current one first, even as an admin.

### Script and agent accounts

With `MANAGE_USERS`, clear **Can log in with a password** (`login_enabled`) for a script account. API keys continue to work. Accounts without password login do not count for [lock-out prevention](#rules-for-administrators). For [scoring scripts](../app/add_history.md), assign `scorer`. Create an API key.

Use [agent controls](../app/scoring-agents.md#agent-keys) for registered scoring agents. You cannot enable password login, reset their password or create personal keys.

### Initial accounts

The first startup creates an administrator from `ADMIN_USERNAME` and `ADMIN_PASSWORD`. Changes to these settings do not rename the account or reset its password. Development and test databases also have two sample accounts.

- `COMPETITOR_USERNAME` and `COMPETITOR_PASSWORD` (defaults `competitor` / `123`)
- `noRolesTestUser` / `123`

New production installations have no sample accounts. On upgrade, the migration disables sample password logins only in databases that received sample data. See [Security](../security.md).

## How permissions work

A user's roles grant permissions. A permission specifies one operation on one object type, such as `view` on `user`. Its uppercase key follows `OPERATION_OBJECT` (`VIEW_USERS`).

Code defines permissions. Only migrations create them. The app lists them read-only (`.ai/decisions/0011.*`).

**CheckAccess** checks each request for all required endpoint keys in the request scope, globally or in [one competition](#roles-in-one-competition). Missing authentication returns 401. Missing permissions after login return 403.

[Inherited permissions](#role-inheritance) count in the assignment scope. The default `admin` role holds each key directly. No single key grants full access.

```mermaid
---
title: How CheckAccess finds a user's permissions
---
graph TB
    User["📱 «schema»<br/>user"]
    UserRole["🔗 «schema»<br/>user_role<br/>competition_id: null = global"]
    Role["🔧 «schema»<br/>role (admin, user, …)<br/>is_system"]
    RolePermission["🔗 «schema»<br/>role_permission"]
    Permission["🔧 «schema»<br/>permission<br/>operation × object_type, key"]
    Check["🏗️ «api»<br/>CheckAccess<br/>every key of @Requires…Permission<br/>in the request's competition"]
    Hierarchy["🔗 «schema»<br/>role_hierarchy<br/>senior → junior"]

    %% Path the check follows
    Check -->|"«depends on» keys"| Permission
    User -->|"«uses»"| UserRole
    UserRole -->|"«uses»"| Role
    Role -->|"«uses»"| RolePermission
    RolePermission -->|"«uses»"| Permission
    %% Followed recursively, in the scope of the assignment
    Role -->|"«inherits» juniors, recursively"| Hierarchy

    classDef table fill:#f8f9fa,stroke:#c92a2a,stroke-width:2px
    classDef api fill:#f8f9fa,stroke:#01579b,stroke-width:3px

    class User,UserRole,Role,RolePermission,Permission table
    class Check api
    class Hierarchy table
```

## Roles in one competition

An assignment can apply globally or to one competition (`user_role.competition_id`). Global roles apply everywhere, subject to conflicts of interest. Under **Assigned** on the role edit page, select `global` (default), `competition` (one for each assignment) or `any` (global or competition).

Competition assignments grant only [scopable permissions](#permission-keys) in that competition. This also applies to inherited permissions. The server rejects global-only permissions on a competition-only role (400).

| Operation in one competition | Endpoint |
| :--- | :--- |
| Edit competition or check times | `PUT /v2/competition/{id}`, `GET /v2/competition/{id}/scores-outside` |
| Manage competitors | `/v2/competition/{competitionId}/competitors…` |
| Archive | `POST /v2/competition/{id}/archive` |
| Criterion results | `/v2/scoring/dashboard/competition/{competitionId}/criteria…` |
| Record points | `POST /v2/scoring/history` (competition in request body) |
| View history, correct or delete scores | `/v2/scoring/history/competition/{competitionId}…` |
| Checks, runs, holds and agents | `/v2/scoring/competition/{competitionId}/…` |

Creation, deletion, criterion links, unarchiving, and listing or restoring deleted competitions require global permissions. [Deletion with scores](deleting-things.md#deleting-scores-and-competitions) also requires global `DELETE_SCORING_RESULTS`. The server retains assignments and keys until the purge. Without scores, assignments and active competition keys block permanent deletion (409), except those of the Server Built-in Agent.

### Conflict of interest

Arbitaja checks each competitor in the competition. You compete there if a competitor links to your account or an unlinked competitor has your email. The comparison ignores case and surrounding spaces. A shared email blocks the permissions below until the correct link or email resolves the conflict.

You cannot receive a role in that competition (409) or create a key for it. Even global roles lose these permissions there.

- `RECORD_SCORING_RESULTS`, `VIEW_UNPUBLISHED_RESULTS`, `VIEW_SCORING_HISTORY`, `EDIT_SCORING_HISTORY`, `DELETE_SCORING_RESULTS`
- `VIEW_SCORING_CHECKS`, `MANAGE_SCORING_CHECKS`, `MANAGE_SCORING_AGENTS`, `ACCESS_COMPETITION_ADMIN`

If your current email matches an unlinked competitor's email in a competition, you cannot change it yourself (409). Deleted competitions do not count. An admin with `MANAGE_USERS` and all your global permissions can change it (`.ai/decisions/0039.*`).

[Competitor links](running-a-competition.md#links-to-users) change user permissions. Creation and removal require `MANAGE_COMPETITORS`, `ASSIGN_ROLES` and all the user's global permissions. The audit log records the two actions. Edit the linked name, email and school in the user profile (`decisions/0035.*`).

### Competition role assignments

You can rename, edit or delete these default roles.

| Role | Assigned | Own keys | Inherits |
| :--- | :--- | :--- | :--- |
| `judge` | in one competition | `VIEW_UNPUBLISHED_RESULTS`, `VIEW_SCORING_HISTORY`, `EDIT_SCORING_HISTORY`, `VIEW_SCORING_CHECKS` | `scorer` (`RECORD_SCORING_RESULTS`), `user` |
| `organiser` | in one competition | `ACCESS_COMPETITION_ADMIN`, `MANAGE_COMPETITIONS`, `ARCHIVE_COMPETITIONS`, `VIEW_UNPUBLISHED_RESULTS`, `VIEW_SCORING_HISTORY`, `VIEW_SCORING_CHECKS`, `MANAGE_SCORING_CHECKS`, `MANAGE_SCORING_AGENTS` | `user` |

Judges inherit permission to record points and see results only in their competition. Organizers manage the competition, checks and agents, see results and history, and archive the competition. They cannot record, correct or delete scores. Before spec 0024, `organiser` inherited `judge` (`decisions/0023.*`). Assign `judge` separately for scoring. By default, only admins delete scores.

**Competition admin** opens details, checks and agents (`decisions/0031.*`). `ACCESS_ADMIN_PANEL` requires a global role. Organizers can use the API for other permitted actions.

1. On the user's edit page, select the role and competition under **Roles**.
2. Select **Add**.
3. Select **Save Roles**.

You can also use the competition form. With `VIEW_USERS`, select a contact. Select **Make this person the organiser** (`VIEW_ROLES` and a role named `organiser`). The contact field alone grants no permission.

For each method, you must have global `ASSIGN_ROLES`. The [admin rules](#rules-for-administrators) check escalation in the competition.

### Session permissions

The frontend uses `GET /v2/user/me/session` for [active roles](#separation-of-duties). It returns global keys and competition keys wherever a competition assignment or conflict changes them.

Profile `permissions` (`GET /v2/user/auth` and `GET /v2/user/{id}`) include all global grants, even inherited grants and roles switched off. They exclude competition keys.

## Role inheritance

A senior role inherits permissions from its juniors and their juniors. Under **Inherits**, select junior roles (`PUT /v2/roles/{id}/juniors`, `MANAGE_ROLES`). The page marks permissions that come only from juniors as “inherited”.

- Assignment scope limits inheritance. A `judge` in competition 12 inherits `scorer` only there. You can assign `scorer` globally or in one competition.
- In addition to the hierarchy above, `admin` inherits `organiser` and `user`. Its direct grants prevent permission loss if `organiser` changes or disappears.
- The server rejects self-links (400), cycles and existing indirect links (409). The database also rejects cycles and redundant links.
- A junior cannot grant permissions you lack (403). Removal must preserve a user who can assign and manage roles (409).
- Clear all senior **Inherits** selections for a junior before deletion (409).
- The audit log records `ROLE_INHERITANCE_ADDED` and `ROLE_INHERITANCE_REMOVED`.

## Permission keys

**Scopable** means a [competition assignment](#roles-in-one-competition) can grant this key. **Default roles** lists direct grants in a new database for `admin`, `user`, `scorer`, `judge` and `organiser`. For example, `judge` inherits `RECORD_SCORING_RESULTS` from `scorer`. Only `admin` and `scorer` appear on that row.

| Key | Operation on object | Allows | Scopable | Default roles |
| :--- | :--- | :--- | :--- | :--- |
| `ACCESS_ADMIN_PANEL` | access `admin_panel` | Open the admin panel (`/admin/…`). | no | admin |
| `ACCESS_COMPETITION_ADMIN` | access `competition_admin` | Open the competition list (`/competition-admin`) with access in any competition. Open `/competition-admin/<id>` for that competition. Details, competitors, criteria, checks setup and agents require separate permissions. | yes | admin, organiser |
| `VIEW_USERS` | view `user` | View users and assignments (`GET /v2/user`, `/v2/user/{id}`, `/v2/user/{id}/roles`) and organizer usernames in competition responses. Effective permissions also require `VIEW_PERMISSIONS`. A role's user list also requires `VIEW_ROLES`. | no | admin |
| `MANAGE_USERS` | manage `user` | Create, edit or delete users and change passwords under the [admin rules](#rules-for-administrators). | no | admin |
| `ASSIGN_ROLES` | assign `role` | Assign or remove roles under **Admin → People → Users → Edit**. The [admin rules](#rules-for-administrators) apply. | no | admin |
| `VIEW_SIGNUPS` | view `signup` | List pending signups. | no | admin |
| `APPROVE_SIGNUPS` | approve `signup` | Approve or decline signups. Create users with `POST /v2/user/create`. | no | admin |
| `VIEW_ROLES` | view `role` | List roles and view role details and permissions (`GET /v2/roles/{id}/permissions`). | no | admin |
| `MANAGE_ROLES` | manage `role` | Create, edit and delete roles. Set permissions. | no | admin |
| `VIEW_PERMISSIONS` | view `permission` | List and view permissions. | no | admin |
| `MANAGE_SOD_CONSTRAINTS` | manage `sod_constraint` | Create, change or delete sets under **Admin → Access → Separation of duties**. `VIEW_ROLES` is sufficient to view sets. | no | admin |
| `MANAGE_API_KEYS` | manage `api_key` | Create and revoke other users' API keys under **Admin → People → Users**, subject to [admin rules](#rules-for-administrators). List all keys under **Admin → Access → API keys** (`GET /v2/api-keys`). You need only a login to list or revoke your own keys. | no | admin |
| `VIEW_AUDIT_LOG` | view `audit_event` | Read **Admin → System → Audit log**. | no | admin |
| `VIEW_COMPETITIONS` | view `competition` | Find competitions by name or competitor. You can open public lists and competition pages without a login. | yes | admin, user |
| `MANAGE_COMPETITIONS` | manage `competition` | Create or delete competitions globally. Edit competitions and manage competitor links in scope. | yes | admin, organiser |
| `VIEW_COMPETITORS` | view `competitor` | List and view competitors. See full names and aliases in competition responses. Other viewers see only public display names. | no | admin |
| `MANAGE_COMPETITORS` | manage `competitor` | Create, edit and delete competitors. | no | admin |
| `VIEW_SCHOOLS` | view `school` | List and view schools. | no | admin |
| `MANAGE_SCHOOLS` | manage `school` | Create, edit and delete schools. | no | admin |
| `VIEW_SCORING_RESULTS` | view `scoring_result` | View results by criterion after publication. | yes | admin, user |
| `VIEW_UNPUBLISHED_RESULTS` | view_unpublished `scoring_result` | View chart updates after `score_showtime`. With `VIEW_SCORING_RESULTS`, view criterion results before publication. | yes | admin, judge, organiser |
| `MANAGE_SCORING_CRITERIA` | manage `scoring_criterion` | View, create, change and delete criteria. Link criteria to competitions. | no | admin |
| `RECORD_SCORING_RESULTS` | record `scoring_result` | Create [personal keys](../app/add_history.md) on your profile. Record points with a key or **Add score**. Use **Set points** and **Release** under **Checks**. Agent accounts inherit this permission from `scorer`. | yes | admin, scorer |
| `VIEW_SCORING_HISTORY` | view `scoring_history` | View all scores, corrections, authors and reasons under **Score history**. View deletions and restorations under **Score changes**. With `VIEW_SCORING_CHECKS`, see scores under **Checks**. | yes | admin, organiser, judge |
| `EDIT_SCORING_HISTORY` | update `scoring_history` | Use **Correct** to add a correction row. The original remains visible. | yes | admin, judge |
| `DELETE_SCORING_RESULTS` | delete `scoring_result` | Delete individual or filtered scores and restore them until the purge. Globally, delete competitions with scores together with `MANAGE_COMPETITIONS`. | yes | admin |
| `ARCHIVE_COMPETITIONS` | archive `competition` | Archive ended competitions with published scores. This makes them read-only. | yes | admin, organiser |
| `UNARCHIVE_COMPETITIONS` | unarchive `competition` | Permit changes to an archived competition again. | no | admin |
| `RESTORE_COMPETITIONS` | restore `competition` | List deleted competitions under **Admin → Competitions → All competitions → Deleted** and restore them until the purge. | no | admin |
| `VIEW_SCORING_CHECKS` | view `scoring_check` | View the **Checks** grid, agent status, run output, checks, scripts, target hosts and competitor variables. With `VIEW_SCORING_HISTORY`, see check output in **Score history**. | yes | admin, organiser, judge |
| `MANAGE_SCORING_CHECKS` | manage `scoring_check` | Create, change or delete checks, scripts, target hosts and competitor variables. **This permits commands on the agent host and competitor machines.** Grant it only to trusted users. | yes | admin, organiser |
| `MANAGE_SCORING_AGENTS` | manage `scoring_agent` | Register, rename, disable and delete [scoring agents](../app/scoring-agents.md). Renew keys. Select competition and competitor defaults. Close or reopen agent scoring. Set SSH logins and host keys for this competition on the Server Built-in Agent. | yes | admin, organiser |
| `MANAGE_BUILTIN_AGENT` | manage `builtin_agent` | Manage server host key checks, default logins, keys, passwords and permitted competitions under **Admin → System → Built-in agent** (spec 0042). | no | admin |

### Keys before spec 0005

Migrations (`db.changelog/migration/0005-rbac-*.xml`) preserved each role’s access.

| Old key | New key |
| :--- | :--- |
| `ADMIN` | `ACCESS_ADMIN_PANEL` and `VIEW_UNPUBLISHED_RESULTS` |
| `EDIT_USERS` | `MANAGE_USERS`, `ASSIGN_ROLES` and `MANAGE_API_KEYS` (phases 2 and 3 give the last two to each role that has `MANAGE_USERS`) |
| `ACCEPT_SIGNUPS` | `APPROVE_SIGNUPS` |
| `CREATE_UPDATE_ROLES` | `MANAGE_ROLES` |
| `CREATE_UPDATE_COMPETITIONS`, `_COMPETITORS`, `_SCHOOLS` | `MANAGE_COMPETITIONS`, `MANAGE_COMPETITORS`, `MANAGE_SCHOOLS` |
| `VIEW_SCORING_DASHBOARD` | `VIEW_SCORING_RESULTS` |
| — | `VIEW_AUDIT_LOG`, new in phase 2, for the `admin` role |
| — | History and archive keys (spec 0024), check and agent keys (spec 0023). See default grants above. |
| `BASIC`, `VIEW_DASHBOARD`, `CREATE_UPDATE_PERMISSIONS`, and any key created through the previous `POST /v2/permissions/create` | Removed because no check used them |

## Suggested roles

| Role | Keys |
| :--- | :--- |
| Competition manager (global) | `ACCESS_ADMIN_PANEL`, `ACCESS_COMPETITION_ADMIN`, `VIEW_USERS`, `VIEW_COMPETITIONS`, `MANAGE_COMPETITIONS`, `VIEW_COMPETITORS`, `MANAGE_COMPETITORS`, `VIEW_SCHOOLS`, `MANAGE_SCHOOLS`, `MANAGE_SCORING_CRITERIA`, `VIEW_SCORING_RESULTS`, `VIEW_UNPUBLISHED_RESULTS` |
| Organizer, judge (seeded, one competition) | see [Roles in one competition](#roles-in-one-competition) |
| Scorer (seeded) | `RECORD_SCORING_RESULTS` |
| Signup moderator | `ACCESS_ADMIN_PANEL`, `VIEW_SIGNUPS`, `APPROVE_SIGNUPS`, `VIEW_SCHOOLS` |
| Role assigner | `ACCESS_ADMIN_PANEL`, `VIEW_USERS`, `VIEW_ROLES`, `ASSIGN_ROLES`, plus each key the assigned roles grant |
| Viewer | the default `user` role is enough |

Access to the admin panel requires `ACCESS_ADMIN_PANEL`.

The global competition manager must have `ACCESS_COMPETITION_ADMIN` to open **Edit** and `VIEW_USERS` to select the organizer. Give this role only to people who may see all users and their role assignments.

## Separation of duties

A named set permits fewer than *n* roles for each user in each scope. The limit *n* (cardinality) must be between 2 and the set size (400). Global roles count in each competition. Separate competitions do not combine. Inherited roles count.

No sets exist initially. For conflicts beyond [competitors in their own competition](#conflict-of-interest), create a set under **Admin → Access → Separation of duties** (`/v2/sod-constraints`, `MANAGE_SOD_CONSTRAINTS`). The audit log records creation, changes and deletion. Membership prevents role deletion (409).

- **Static** sets limit roles a user holds. An assignment or inheritance that reaches *n* fails with 409 and the set name. The server rejects new or changed sets that conflict with existing assignments (409, user list).
- **Dynamic** sets limit active roles. Users can hold these roles together but must activate assigned roles in **Roles** on the top bar (`PUT /v2/user/me/session/active-roles`). Activation of the *n*th role fails (409). Roles outside dynamic sets stay active. API keys use all roles the owner holds.

### Changes during a session

The server checks assignments and selections on each request. Assignment changes apply on the next request. If assignments, inheritance or set changes cause a conflict, the server switches off the conflicting selected roles. Select a permitted combination under **Roles**.

A successful switch refreshes **Roles** in all tabs of this session. Other sessions keep their selections. A refusal keeps the previous checkboxes and count.

A change to history or check access closes the affected tab and clears results. Reopen an available tab to reload data. Loss of `RESTORE_COMPETITIONS` closes **Deleted** and clears the list. Loss of page access returns you to the home page.

### Inherited conflicts

The server checks assignments, inheritance and set changes with all switches off. These changes include deletion. Suppose two senior roles each inherit one member of a set that permits only one active member. The second assignment fails (409).

For existing conflicts, the server blocks inheritance through conflicting roles in the affected scope. Assigned roles keep direct permissions. Remove an assignment or link. The next request uses the corrected permissions.

A dynamic set cannot contain a role and its direct or indirect junior. The server checks set and hierarchy edits in sequence, even with simultaneous admins. A violation returns 400 and leaves hierarchy, sets and assignments intact.

## Rules for roles

- Names must be unique (409). Descriptions are optional and appear in the role list.
- System roles (`is_system`, “system” badge) include `user`, `admin` and `scorer`. You can change their permissions. Renaming and deletion fail (409).
- Assigned roles cannot be deleted (409).
- Scope changes must fit existing assignments and permissions (409). A competition-only role cannot have global assignments or global-only permissions. A global-only role cannot have competition assignments. Database triggers enforce these rules.

See [deletion rules](deleting-things.md) and `.ai/decisions/0010.*`.

## Rules for administrators

NIST RBAC administrator rules apply to roles, grants and assignments.

1. **No privilege escalation.** You must hold each permission you grant, also during role creation. To add or remove a role for another user, you must have all permissions it grants in that scope. A failure returns 403 with missing keys and cancels the request. This restriction excludes removal of your own assignments and revocation of permissions from a role.
2. **No self-assignment.** You can remove your own roles but cannot assign new ones to yourself (403).
3. **No lock-out.** At least one user with password login must keep `ASSIGN_ROLES` and `MANAGE_ROLES` together. The server rejects role removal, permission revocation or account deletion that breaks this rule (409). Nothing changes.
4. **No takeover.** Changes to another user's password, username, profile or login, and account deletion, require `MANAGE_USERS` and all their global permissions. Thus, an administrator with fewer permissions cannot take control of the account through a password reset. Creation or revocation of another user's API key requires `MANAGE_API_KEYS` and all their permissions in the key's scope. Failure returns 403 with missing keys (`.ai/decisions/0040.*`).

**Agent exception.** Registration requires only `MANAGE_SCORING_AGENTS` to give the account `scorer` in one competition. Organizers do not need permission to score. The account can report only check outcomes through the [agent API](../app/scoring-agents.md). The backend creates Server Built-in Agent accounts without an actor or grantor (spec 0042, `.ai/decisions/0037.*`).

### Assignment requests

The user editor shows each grantor (`user_role.granted_by_user_id`). The role editor lists users, grantors and competitions. For each request, you must have `ASSIGN_ROLES`.

- `PUT /v2/user/{id}/roles` replaces all assignments. Send `assignments`, for example `[{"role_id": 4, "competition_id": 1}, {"role_id": 1}]`. The older `roleIds` format sets only global roles and removes all other assignments.
- `POST /v2/user/{id}/roles` adds one assignment with `{"role_id", "competition_id"}`.

## Reviewing access and the audit log

| Information | Page or endpoint | Required access |
| :--- | :--- | :--- |
| Roles and grantors. `?inherited=true` includes inherited roles (`inherited_from`). | User editor, `GET /v2/user/{id}/roles` | `VIEW_USERS` |
| Effective permissions globally or in `?competition_id=` | `GET /v2/user/{id}/permissions` | `VIEW_USERS` and `VIEW_PERMISSIONS` |
| Your global and competition permissions | `GET /v2/user/me/session` | Login |
| Users with a role. `?inherited=true` includes users with senior roles. | Role editor, `GET /v2/roles/{id}/users` | `VIEW_ROLES` and `VIEW_USERS` |
| Role permissions, optionally by object type. `?inherited=true` includes juniors. | `GET /v2/roles/{id}/permissions?object_type=user` | `VIEW_ROLES` |
| Junior and senior roles | Role editor, `GET /v2/roles/{id}/hierarchy` | `VIEW_ROLES` |
| Separation-of-duties sets | **Admin → Access → Separation of duties**, `GET /v2/sod-constraints` | `VIEW_ROLES` |
| Audit log, newest first by page. Filters include `action`, `actor_user_id`, `target_user_id` and `role_id`. | **Admin → System → Audit log**, `GET /v2/audit-events` | `VIEW_AUDIT_LOG` |

The server writes the audit entry in the same transaction as the change. It records the actor and names at that time. The app does not change or delete entries. Names remain available after account or role deletion.

| Area | Audit events |
| :--- | :--- |
| Accounts | Direct creation, signup approval, declined signup (username and email), deletion, login activation or deactivation, password change or reset. Username and email changes show previous and new values, also for changes by others. |
| Access | Role and set creation, edits and deletion. Permission grants and revocations, assignments and removals (with competition), inheritance changes, API key creation and revocation. |
| Competitors | User links and removals. User deletion removes links automatically. |
| Competitions | Archive, unarchive, deletion, restoration and each purge. |
| Scores | In-app additions, corrections, deletions, restorations, holds and releases. |
| Agents | Registration, changes, renames (previous name), default selection, key renewal, deletion, competitor assignments and closing or reopening agent scoring. |
| Checks | Changes to checks, scripts, target hosts and competitor variables. |
