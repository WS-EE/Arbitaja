# Users, roles and permissions

Audience: admins; developers adding endpoints · Describes: `pam/core/domain/enums/PermissionCode.java`, `CheckAccessService`, the `@Requires*Permission` annotations on the `*ControllerV2` classes, `PermissionPersistenceAdapter`, `AccessAdministrationRules`, `AuditTrail`, `ReviewAccessService`, `ApiKeyService`, `AgentAccountService`, `EffectivePermissions`, `ManageUserRolesService`, `GetUserService`, `CreateUserService`, `UpdateUserService`, `Passwords`, `userProfile.vue`, `roleSwitcher.vue`, `GetSessionService`, `ManageRoleHierarchyService`, `SeparationOfDuties`, `ManageSodConstraintsService`, `SessionPermissions`, `db.changelog/migration/0005-*.xml`, `0024-score-history-and-archiving.xml`, `0023-scoring-agents.xml`, `0030-agent-routing-and-competition-admin.xml`, `0042-built-in-agent.xml`, `AuditAction`, `app/frontend/src/router/index.ts` · Checked against code: 2026-12-24

Arbitaja uses role-based access control (RBAC) after the NIST model (ANSI/INCITS 359-2012). Spec `.ai/specs/0005.*` describes the whole model and the phases it is built in; this page describes what works today.

## Signups and users

- **Signups.** Anyone can ask for an account on the signup page (`/login/2`): username, full name, email and password. The request waits under **Admin → People → Signup approvals**, where someone with `APPROVE_SIGNUPS` approves it (choosing the school) or declines it.
- **Direct account creation.** With `MANAGE_USERS`, you can create users under **Admin → People → Users** (`POST /v2/user/admin-create`). The separate `POST /v2/user/create` endpoint requires `APPROVE_SIGNUPS`. Supply a full name and an email address for each user, including script accounts.
- **The `user` role.** Every new user gets the `user` role automatically.
- **Usernames are unique.** A name is taken when a user **or a pending signup** has it: signing up, creating a user, approving a signup (under its own or a new name), renaming a user and registering a scoring agent all refuse it with 409 `User with username already exists: <name>`, so a pending signup can't be blocked by a user created with its name meanwhile. Names are case-sensitive. A username may contain only the letters A-Z and a-z, digits, `.`, `_` and `-`, on signup and when it is changed.
- **Passwords.** Use at least 8 characters when you sign up, create an account, change a password or reset a password. Existing passwords still work. To change your own password, enter your current password first. This also applies to admins.
- **Profiles.** You can change your own profile. The profile shows your current school. With `VIEW_SCHOOLS`, you can select a school from the list. Without this permission, the page does not request the list. When you save other changes, the school stays the same.
- **Email.** If your email matches an unlinked competitor, you cannot change it yourself (HTTP 409). See [Who counts as competing](#roles-in-one-competition). The audit log records each email change.
- **Account administration.** To change another user's profile, username, login or password, you need `MANAGE_USERS` and all their permissions. This rule also applies to account deletion. See [Rules for administrators](#rules-for-administrators) and `.ai/decisions/0040.*`. If you reset another user's password, rename them or disable their login, the server ends their sessions. If you rename yourself, your session stays open.
- **Registered scoring agents.** Use the [agent controls](../app/scoring-agents.md#agent-keys) to manage these accounts. You cannot enable password login, reset the password or create a personal key for an agent.
- **Script accounts.** Someone with `MANAGE_USERS` can turn off **Can log in with a password** on a user's page (`login_enabled`). The user then can't log in, but their API keys keep working. Use this for accounts that only record scores from scripts: give them the `scorer` role and an API key ([../app/add_history.md](../app/add_history.md)). Users who can't log in don't count for the [lock-out rule](#rules-for-administrators).
- **Initial accounts.** On first startup, the server creates an administrator from `ADMIN_USERNAME` and `ADMIN_PASSWORD`. A later change to these settings does not rename the administrator or reset the password. Development and test databases also have two sample accounts.
  - a sample competitor, from `COMPETITOR_USERNAME` and `COMPETITOR_PASSWORD` (default `competitor` / `123`)
  - `noRolesTestUser` / `123`

  A new production installation has no sample accounts. On an upgrade, the migration disables password login for sample accounts only if the database received sample data. See [Security](../security.md).

## How permissions work

- A user has **roles**, and a role has **permissions**.
- A **permission is one operation on one object type**, for example `view` on `user`. Its key is `OPERATION_OBJECT` in upper case (`VIEW_USERS`). Permissions are defined by the code and created only by database migrations, so the permission list is read-only in the app (`.ai/decisions/0011.*`).
- Every check goes through one function, **CheckAccess**: it collects the permissions of the user's roles **in the scope of the request** (globally, or in one competition; see [Roles in one competition](#roles-in-one-competition)) and allows the request only if it holds **every** key the endpoint needs. Without a login an endpoint that needs a permission answers 401; with a login but a missing key, 403.
- **Roles inherit roles.** A senior role has every permission of its junior roles, and of their juniors, in the scope of the assignment (see [Role inheritance](#role-inheritance)).
- **No key is a superuser.** The `admin` role can do everything only because it has every key.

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

A role assignment is either **global** or **limited to one competition** (`user_role.competition_id`). This is how judges and organisers get rights in their own competition only.

- **Where a role may be assigned** is set on the role: *everywhere* (`global`, the default), *in one competition at a time* (`competition`), or *both* (`any`). Pick it on the role's edit page under **Assigned**.
- **Only scopable permissions count in a competition.** A competition assignment gives only the role's permissions marked "Scopable" in the [table below](#permission-keys), and only in that competition. A role assignable only in a competition can't hold the others at all (400).
- **Global assignments count everywhere.** An admin, whose role is global, can do everything in every competition.
- **Which endpoints check a competition:** editing a competition and its competitors (`PUT /v2/competition/{id}`, `GET /v2/competition/{id}/scores-outside`, `/v2/competition/{competitionId}/competitors…`), archiving it (`POST /v2/competition/{id}/archive`), the per-criterion results (`/v2/scoring/dashboard/competition/{competitionId}/criteria…`), recording points (`POST /v2/scoring/history`, the competition in the body), the score history with its corrections and deletes (`/v2/scoring/history/competition/{competitionId}…`), and the checks, runs, holds and scoring agents (`/v2/scoring/competition/{competitionId}/…`). Creating and deleting competitions, linking criteria to them, unarchiving, and listing and restoring deleted competitions need the key globally; so does deleting a competition with scores (`DELETE_SCORING_RESULTS`, see [deleting-things.md](deleting-things.md)).
- **Conflict of interest.** A user whose personal data belongs to a competitor in a competition can't be given a role in that competition (409), and is denied `RECORD_SCORING_RESULTS`, `VIEW_UNPUBLISHED_RESULTS`, `VIEW_SCORING_HISTORY`, `EDIT_SCORING_HISTORY`, `DELETE_SCORING_RESULTS`, `VIEW_SCORING_CHECKS`, `MANAGE_SCORING_CHECKS`, `MANAGE_SCORING_AGENTS` and `ACCESS_COMPETITION_ADMIN` there, **even through a global role**. They can't create an API key for it either.
  - **Who counts as competing.** A user competes in a competition when a competitor in it is **linked** to them, or when an unlinked competitor in it has the user's email (trimmed, case ignored). The email match is a safety net for links nobody made yet: it fails closed, so a judge who shares an email with a competitor loses these rights there until the link is made or one email is corrected. The judge can't correct it themselves: changing your own email while an unlinked competitor in a competition that isn't deleted has it is refused (409); someone with `MANAGE_USERS` who outranks you can change it (`.ai/decisions/0039.*`). Linking and unlinking (on the competitor's form) need `MANAGE_COMPETITORS`, `ASSIGN_ROLES` and every permission that user holds, because they change that user's rights, and both are in the audit log. A linked competitor's name, email and school are the user's, changed on the user's profile. See `decisions/0035.*`.
- **Seeded competition roles** (not system roles: they can be renamed, changed or deleted):

  | Role | Assigned | Own keys | Inherits |
  | :--- | :--- | :--- | :--- |
  | `judge` | in one competition | `VIEW_UNPUBLISHED_RESULTS`, `VIEW_SCORING_HISTORY`, `EDIT_SCORING_HISTORY`, `VIEW_SCORING_CHECKS` | `scorer` (`RECORD_SCORING_RESULTS`), `user` |
  | `organiser` | in one competition | `ACCESS_COMPETITION_ADMIN`, `MANAGE_COMPETITIONS`, `ARCHIVE_COMPETITIONS`, `VIEW_UNPUBLISHED_RESULTS`, `VIEW_SCORING_HISTORY`, `VIEW_SCORING_CHECKS`, `MANAGE_SCORING_CHECKS`, `MANAGE_SCORING_AGENTS` | `user` |

  Through inheritance a judge also records points and sees results, in their competition only. An organiser runs the competition, sets up its checks and agents, sees its results and score history and archives it, but doesn't record, correct or delete scores (`decisions/0023.*`; until spec 0024 the organiser inherited `judge`). Make the organiser a judge too if they should score. Deleting scores is the admin's alone by default. An organiser has no `ACCESS_ADMIN_PANEL` (it isn't scopable), but `ACCESS_COMPETITION_ADMIN` opens the competition admin page of their competition (its details, checks and agents; **Competition admin** in the main menu, `decisions/0031.*`). For anything else they use the API, or an admin gives them a global role that opens the panel.
- **Giving someone a competition role:** on the user's edit page, under **Roles**, pick the role and the competition and press **Add**, then **Save Roles**; or, on the competition's form, tick **Make this person the organiser** next to the organizer. The organizer field alone grants no rights. To select a user, you need `VIEW_USERS`. The checkbox requires `VIEW_ROLES`, `ASSIGN_ROLES` and a role named `organiser`. Both methods need `ASSIGN_ROLES` (globally) and follow the [rules for administrators](#rules-for-administrators), with the escalation check run in that competition.
- For a competition without scores, role assignments and active competition keys block permanent deletion (409). The Server Built-in Agent is exempt. For an archived competition with scores, [deletion](deleting-things.md) keeps the assignments and keys until the purge.
- **What the signed-in user holds:** `GET /v2/user/me/session` returns the global keys and, for every competition where they differ (a competition role, or a competition you compete in), that competition's keys, counting only the roles active in the session ([Separation of duties](#separation-of-duties)). The frontend uses it to show only what will work. (The user profile, `GET /v2/user/auth` and `GET /v2/user/{id}`, lists `permissions` too: the keys the user holds globally, inherited ones included, from every role they hold. It leaves out competition keys and counts roles switched off in the session, so use the session for what works now.)

## Role inheritance

A role can **inherit** other roles (its *juniors*): users with the role get the juniors' permissions too, and those of the juniors' juniors. Set it on a role's edit page under **Inherits** (`PUT /v2/roles/{id}/juniors`, `MANAGE_ROLES`); the page marks permissions the role has only through inheritance as "inherited".

- **Inheritance applies in the scope of the assignment.** A `judge` in competition 12 is a `scorer` in competition 12 only. A competition assignment still gives only scopable permissions, inherited ones included.
- **Seeded hierarchy:** `admin` inherits `organiser` and `user`; `organiser` inherits `user`; `judge` inherits `scorer` and `user`. `admin` also keeps every key itself, so changing or deleting `organiser` never weakens it. `scorer` may be assigned globally or in one competition.
- The server rejects a link from a role to itself (HTTP 400). It rejects a cycle or a link that already exists through another role (HTTP 409). A junior role cannot give you permissions that you lack (HTTP 403). You cannot remove a junior role if nobody could then assign and manage roles (HTTP 409). The database also rejects cycles and links that already exist through another role.
- A role that another role inherits can't be deleted (409): remove it from their **Inherits** first.
- Every change is recorded in the audit log (`ROLE_INHERITANCE_ADDED`, `ROLE_INHERITANCE_REMOVED`).

## Permission keys

"Scopable" marks the permissions that count in a competition assignment ([Roles in one competition](#roles-in-one-competition)).

| Key | Operation on object | Allows | Scopable | Default roles |
| :--- | :--- | :--- | :--- | :--- |
| `ACCESS_ADMIN_PANEL` | access `admin_panel` | the admin panel (`/admin/…` pages) | no | admin |
| `ACCESS_COMPETITION_ADMIN` | access `competition_admin` | the competition admin page (`/competition-admin/<id>`: the details, competitors, criteria, checks setup and agents of one competition, each tab also needing its own key) and the list of those pages (`/competition-admin`, held in any competition) | yes | admin, organiser |
| `VIEW_USERS` | view `user` | list and view users and their role assignments (`GET /v2/user`, `/v2/user/{id}`, `/v2/user/{id}/roles`); a user's effective permissions, together with `VIEW_PERMISSIONS`; a role's users, together with `VIEW_ROLES`; see the organizer's username in competition responses | no | admin |
| `MANAGE_USERS` | manage `user` | create users directly, edit or delete any user, change their passwords | no | admin |
| `ASSIGN_ROLES` | assign `role` | give users roles and take them away (**Admin → People → Users → Edit**), within the [rules for administrators](#rules-for-administrators) | no | admin |
| `VIEW_SIGNUPS` | view `signup` | list pending signups | no | admin |
| `APPROVE_SIGNUPS` | approve `signup` | approve or decline signups, create a user with `POST /v2/user/create` | no | admin |
| `VIEW_ROLES` | view `role` | list and view roles and their permissions (`GET /v2/roles/{id}/permissions`) | no | admin |
| `MANAGE_ROLES` | manage `role` | create, edit and delete roles and set their permissions | no | admin |
| `VIEW_PERMISSIONS` | view `permission` | list and view permissions | no | admin |
| `MANAGE_SOD_CONSTRAINTS` | manage `sod_constraint` | create, change and delete separation-of-duties sets (**Admin → Access → Separation of duties**); seeing them needs only `VIEW_ROLES` | no | admin |
| `MANAGE_API_KEYS` | manage `api_key` | create and revoke other users' API keys (on their page under **Admin → People → Users**), and see every key (**Admin → Access → API keys**, `GET /v2/api-keys`). Creating or revoking another user's key also needs every permission they hold in the key's scope ([rules for administrators](#rules-for-administrators)). Your own keys need no permission to list or revoke. | no | admin |
| `VIEW_AUDIT_LOG` | view `audit_event` | read the audit log (**Admin → System → Audit log**) | no | admin |
| `VIEW_COMPETITIONS` | view `competition` | look up competitions by name or by competitor. Listing and opening competitions needs no login at all. | yes | admin, user |
| `MANAGE_COMPETITIONS` | manage `competition` | create, edit and delete competitions, and manage their competitors and criteria links | yes | admin, organiser |
| `VIEW_COMPETITORS` | view `competitor` | list and view competitors; see competitors' full names and aliases in competition responses (others see only the public display name) | no | admin |
| `MANAGE_COMPETITORS` | manage `competitor` | create, edit and delete competitors | no | admin |
| `VIEW_SCHOOLS` | view `school` | list and view schools | no | admin |
| `MANAGE_SCHOOLS` | manage `school` | create, edit and delete schools | no | admin |
| `VIEW_SCORING_RESULTS` | view `scoring_result` | per-criterion results on competition pages, once scores are published | yes | admin, user |
| `VIEW_UNPUBLISHED_RESULTS` | view_unpublished `scoring_result` | per-criterion results before they are published, and the score chart past `score_showtime` | yes | admin, judge, organiser |
| `MANAGE_SCORING_CRITERIA` | manage `scoring_criterion` | everything about criteria, including viewing them and linking them to competitions | no | admin |
| `RECORD_SCORING_RESULTS` | record `scoring_result` | record points with a personal API key or with **Add score** on the competition page, create your own keys on your profile ([../app/add_history.md](../app/add_history.md)), and **Set points** / **Release** on the Checks tab. Scoring agents' accounts get it through `scorer`. | yes | admin, scorer |
| `VIEW_SCORING_HISTORY` | view `scoring_history` | the competition's **Score history** tab (every recorded score, corrections, who recorded it, reasons) and the **Score changes** view of deletes and restores; with `VIEW_SCORING_CHECKS`, the scores in the **Checks** tab | yes | admin, organiser, judge |
| `EDIT_SCORING_HISTORY` | update `scoring_history` | **Correct** a score: the correction is a new row, the old one stays visible | yes | admin, judge |
| `DELETE_SCORING_RESULTS` | delete `scoring_result` | delete scores one at a time or by filter, and restore them until the purge; globally, also delete a competition that has scores | yes | admin |
| `ARCHIVE_COMPETITIONS` | archive `competition` | archive an ended competition with published scores, making it read-only | yes | admin, organiser |
| `UNARCHIVE_COMPETITIONS` | unarchive `competition` | make an archived competition changeable again | no | admin |
| `RESTORE_COMPETITIONS` | restore `competition` | list deleted competitions (**Admin → Competitions → All competitions → Deleted**) and restore them until the purge | no | admin |
| `VIEW_SCORING_CHECKS` | view `scoring_check` | the competition page's **Checks** tab (the run grid, agent status and each run's output) and reading checks, scripts, target hosts and competitor variables; with `VIEW_SCORING_HISTORY`, the check output kept with a score in the **Score history** tab | yes | admin, organiser, judge |
| `MANAGE_SCORING_CHECKS` | manage `scoring_check` | create, change and delete checks, scripts, target hosts and competitor variables. **Whoever holds it can run commands** on the agent's host and competitors' machines, so give it only to people you trust with them. | yes | admin, organiser |
| `MANAGE_SCORING_AGENTS` | manage `scoring_agent` | register, rename, disable and delete scoring agents, renew their keys, choose the competition's default agent, give competitors their own agent, close or reopen agent scoring, and set the Server Built-in Agent's SSH logins and host keys in the competition ([../app/scoring-agents.md](../app/scoring-agents.md)) | yes | admin, organiser |
| `MANAGE_BUILTIN_AGENT` | manage `builtin_agent` | the Server Built-in Agent's server settings: host key checking, the server's default logins and their keys and passwords, and which competitions may use them (**Admin → System → Built-in agent**, spec 0042) | no | admin |

**Default roles** lists the direct grants in a new database. It covers the system roles (`admin`, `user`, `scorer`) and the [competition roles](#roles-in-one-competition) (`judge`, `organiser`). For example, a judge inherits `RECORD_SCORING_RESULTS` from `scorer`, so only `admin` and `scorer` appear on that row.

### Keys before spec 0005

The migrations (`db.changelog/migration/0005-rbac-*.xml`) renamed the old keys and kept what every role could do:

| Old key | New key |
| :--- | :--- |
| `ADMIN` | `ACCESS_ADMIN_PANEL` and `VIEW_UNPUBLISHED_RESULTS` |
| `EDIT_USERS` | `MANAGE_USERS`, `ASSIGN_ROLES` and `MANAGE_API_KEYS` (phases 2 and 3 give the last two to every role that has `MANAGE_USERS`) |
| `ACCEPT_SIGNUPS` | `APPROVE_SIGNUPS` |
| `CREATE_UPDATE_ROLES` | `MANAGE_ROLES` |
| `CREATE_UPDATE_COMPETITIONS`, `_COMPETITORS`, `_SCHOOLS` | `MANAGE_COMPETITIONS`, `MANAGE_COMPETITORS`, `MANAGE_SCHOOLS` |
| `VIEW_SCORING_DASHBOARD` | `VIEW_SCORING_RESULTS` |
| — | `VIEW_AUDIT_LOG`, new in phase 2, for the `admin` role |
| — | the history and archive keys (spec 0024) and the check and agent keys (spec 0023), new keys with the default roles in the table above |
| `BASIC`, `VIEW_DASHBOARD`, `CREATE_UPDATE_PERMISSIONS`, and any key created through the old `POST /v2/permissions/create` | removed: they gated nothing |

## Suggested roles

| Role | Keys |
| :--- | :--- |
| Competition manager (global) | `ACCESS_ADMIN_PANEL`, `ACCESS_COMPETITION_ADMIN`, `VIEW_USERS`, `VIEW_COMPETITIONS`, `MANAGE_COMPETITIONS`, `VIEW_COMPETITORS`, `MANAGE_COMPETITORS`, `VIEW_SCHOOLS`, `MANAGE_SCHOOLS`, `MANAGE_SCORING_CRITERIA`, `VIEW_SCORING_RESULTS`, `VIEW_UNPUBLISHED_RESULTS` |
| Organiser, judge (seeded, one competition) | see [Roles in one competition](#roles-in-one-competition) |
| Scorer (seeded) | `RECORD_SCORING_RESULTS` |
| Signup moderator | `ACCESS_ADMIN_PANEL`, `VIEW_SIGNUPS`, `APPROVE_SIGNUPS`, `VIEW_SCHOOLS` |
| Role assigner | `ACCESS_ADMIN_PANEL`, `VIEW_USERS`, `VIEW_ROLES`, `ASSIGN_ROLES`, plus every key of the roles they should hand out |
| Viewer | the default `user` role is enough |

Any role that should open the admin panel needs `ACCESS_ADMIN_PANEL`.

The global competition manager needs `ACCESS_COMPETITION_ADMIN` to open **Edit** and `VIEW_USERS` to select the organizer. Give this role only to people who may see all users and their role assignments.

## Separation of duties

A **separation-of-duties set** is a named group of roles with a limit (cardinality *n*, at least 2): nobody may have *n* or more of them. None are seeded; create them under **Admin → Access → Separation of duties** (`/v2/sod-constraints`, `MANAGE_SOD_CONSTRAINTS`) when a real conflict comes up. Competitors in their own competition are already covered by the [conflict-of-interest rule](#roles-in-one-competition).

- **Static** sets limit what a user **holds**: an assignment, or a new inheritance, that would give someone *n* roles of the set (inherited roles count) is refused with 409 naming the set. A static set that existing users already break can't be created or changed (409, listing them).
- **Dynamic** sets limit what a user has **switched on**: they may hold the roles, but each is off until they turn it on under **Roles** in the top bar (`PUT /v2/user/me/session/active-roles`), and turning on the *n*th is refused (409). The server checks the selection again on each request. If assignments, inheritance or a set change cause a conflict, the server switches off the selected roles that caused it. Open **Roles** and select a permitted combination. Other sessions keep their own selections. Every role outside a dynamic set is always on, and a role assigned or removed takes effect on the next request. API keys use every role their user holds.
- After a successful switch, each browser tab in the same session reads the current selection from the server. The **Roles** menu shows this selection. If the server refuses a change, the checkboxes and the count keep the previous selection.
- If a switch changes your access to score history or checks, the open tab closes and clears the previous results. Reopen an available tab to load its data. If you lose `RESTORE_COMPETITIONS`, **Deleted** closes and clears the list. If you lose access to the page itself, you return to the home page.
- Sets count **per scope**: roles in different competitions don't add up, but a global role counts in every competition.
- **Inherited roles count even with all switches off.** For example, two senior roles can each inherit one member of a set that permits only one active member. The server refuses the second assignment with HTTP 409. It also checks changes to inheritance and changes to sets, including deletion.
- **Existing conflicts.** The server blocks inheritance through the conflicting roles in the affected scope. The assigned roles keep their direct permissions. Remove an assignment or an inheritance link to correct the conflict. The change takes effect on the next request.
- A dynamic set cannot contain two roles if one inherits the other, directly or through other roles. The server checks this rule when you edit a set and when you edit the hierarchy. If two admins make these changes at the same time, the server finishes one change before it checks the other. If a change breaks the rule, the server returns HTTP 400. The rejected change has no effect on the hierarchy, sets or assignments.
- The cardinality must be at most the number of roles in the set (400). A role in a set can't be deleted (409).
- Creating, changing and deleting sets is in the audit log.

## Rules for roles

- Role names are unique; a second role with the same name is refused (409).
- **System roles** (`is_system`; the seeded `user`, `admin` and `scorer`) can't be renamed or deleted (409). Their permissions can be changed. The role list marks them with a "system" badge.
- A role that is still assigned to users can't be deleted (409).
- A role has an optional description, shown in the role list.
- A role's scope can't change while existing assignments or permissions break it: making a role competition-only while it is assigned globally or holds a permission that isn't scopable, or global-only while it is assigned in competitions, is refused with 409. The database enforces the same with triggers.

See [deleting-things.md](deleting-things.md) and `.ai/decisions/0010.*`.

## Rules for administrators

Every change to roles, grants and assignments follows the first three rules (NIST RBAC administrative functions); changes to other people's accounts follow the fourth:

- **No privilege escalation.** You can assign a role, or grant a permission to a role (also when creating it), only if you hold every permission it gives. Otherwise the change is refused with 403, and the message lists the keys you lack. Taking a role away from **another** user needs the same: every permission that assignment gives (in its competition, for a competition assignment), or the whole request is refused with 403 and changes nothing. Removing your own roles and revoking permissions from a role are not limited this way. One exception: registering a scoring agent gives its account `scorer` in the competition with only `MANAGE_SCORING_AGENTS`, because that account can only report check outcomes through the agent API ([../app/scoring-agents.md](../app/scoring-agents.md)); so an organiser, who doesn't record points, can register agents. The Server Built-in Agent's account is made by the backend itself, with no actor and no grantor on its assignment (spec 0042, `.ai/decisions/0037.*`).
- **No self-assignment.** Nobody gives themselves new roles (403). You can remove your own roles.
- **No lock-out.** At least one user must keep both `ASSIGN_ROLES` and `MANAGE_ROLES`. Removing a role from a user, revoking a permission from a role, or deleting a user that would leave nobody with both is refused with 409, and nothing changes.
- **No takeover.** Changing another user's password, username, profile or login, or deleting them, needs every global permission they hold, besides `MANAGE_USERS`. Otherwise someone with only `MANAGE_USERS` could reset an admin's password and log in as them. Creating or revoking another user's API key needs every permission they hold in the key's scope, besides `MANAGE_API_KEYS`. The refusal is 403, and the message lists the keys you lack (`.ai/decisions/0040.*`).

Each assignment records who granted it (`user_role.granted_by_user_id`). The user editor shows it next to each role, and a role's edit page lists its users with their grantors and competitions.

`PUT /v2/user/{id}/roles` replaces every assignment: send `assignments` (`[{"role_id": 4, "competition_id": 1}, {"role_id": 1}]`; the older `roleIds` form sets global roles only and removes the rest). `POST /v2/user/{id}/roles` with one `{"role_id", "competition_id"}` adds a single assignment. Both need `ASSIGN_ROLES`.

## Reviewing access and the audit log

| What | Where | Needs |
| :--- | :--- | :--- |
| A user's roles, with who granted them; with `?inherited=true` also the roles they inherit (`inherited_from`) | user edit page; `GET /v2/user/{id}/roles` | `VIEW_USERS` |
| A user's effective permissions, globally or with `?competition_id=` in one competition | `GET /v2/user/{id}/permissions` | `VIEW_USERS` and `VIEW_PERMISSIONS` |
| Your own permissions, globally and per competition | `GET /v2/user/me/session` | a login |
| The users who have a role; with `?inherited=true` also those who get it through a senior role | role edit page; `GET /v2/roles/{id}/users` | `VIEW_ROLES` and `VIEW_USERS` |
| A role's permissions, optionally on one object type; with `?inherited=true` also its juniors' | `GET /v2/roles/{id}/permissions?object_type=user` | `VIEW_ROLES` |
| The roles a role inherits and is inherited by | role edit page; `GET /v2/roles/{id}/hierarchy` | `VIEW_ROLES` |
| Separation-of-duties sets | **Admin → Access → Separation of duties**; `GET /v2/sod-constraints` | `VIEW_ROLES` |
| The audit log | **Admin → System → Audit log**; `GET /v2/audit-events` (paged, newest first; filters `action`, `actor_user_id`, `target_user_id`, `role_id`) | `VIEW_AUDIT_LOG` |

The audit log records, in the same transaction as the change: users created (directly or by approving a signup) and deleted, signups declined (with the username and email), roles created, updated and deleted, permissions granted and revoked, roles assigned and removed (with the competition), inheritance added and removed, separation-of-duties sets created, changed and deleted, password login turned on and off, passwords changed by their owner or reset by someone else, users renamed (old and new name), emails changed (old and new email, by the owner or someone else), competitors linked to and unlinked from a user (also when deleting the user unlinks them), and API keys created and revoked. For competitions it records scores added in the app, corrected, deleted and restored; competitions archived, unarchived, deleted and restored, and each purge; scoring agents registered, changed (renamed, with the old name), made the default, given a new key and deleted, and competitors given their own agent; checks, scripts, target hosts and competitor variables changed; scores held and released; and agent scoring closed and reopened. Each entry stores who did it and the names involved at that moment, so it stays readable after the user or role is deleted. Entries are never changed or deleted by the app.
