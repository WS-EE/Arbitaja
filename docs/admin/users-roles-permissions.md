# Users, roles and permissions

Audience: admins; developers adding endpoints · Describes: `pam/core/domain/enums/PermissionCode.java`, the `@Requires*Permission` annotations on the `*ControllerV2` classes, `PermissionPersistenceAdapter`, `Role.DEFAULT_ROLE_NAME`, `db.changelog/data/seed-basic-data.xml`, `app/frontend/src/router/index.ts` · Checked against code: 2026-12-06

## Signups and users

- **Signups.** Anyone can ask for an account on the signup page (`/login/2`): username, full name, email and password. The request waits under **Admin → Signup Approve**, where someone with `ACCEPT_SIGNUPS` approves it (choosing the school) or declines it.
- **Creating users directly.** Someone with `EDIT_USERS` can create users under **Admin → Users**.
- **The `user` role.** Every new user gets the `user` role automatically.
- **Profiles and passwords.** Users can change their own profile and password. Changing someone else's needs `EDIT_USERS`.
- **Seeded accounts.** On first start the database gets three accounts:
  - the admin account, from `ADMIN_USERNAME` and `ADMIN_PASSWORD`
  - a sample competitor, from `COMPETITOR_USERNAME` and `COMPETITOR_PASSWORD` (default `competitor` / `123`)
  - `noRolesTestUser` / `123`

  Change or delete the last two on a live server; see [../security.md](../security.md).

## How permissions work

- A user has **roles**, and a role has **permissions**. Each permission is a key such as `VIEW_USERS`.
- A user can do something if **any one of their roles directly includes** the key that the action needs.
- **Role inheritance is not used for checks.** Roles have parent and child links (`role_relation`; `admin` is the parent of `user`), but permission checks ignore them. Grant keys to each role explicitly.
- **`ADMIN` is a key like any other, not a superuser.** The `admin` role can do everything only because it has been given every key. The `ADMIN` key itself:
  - opens the admin panel
  - lets a user see unpublished per-criterion results
  - lets a user see the score chart past `score_showtime`

```mermaid
---
title: How a permission check finds a user's keys
---
graph TB
    User["📱 «schema»<br/>user"]
    UserRole["🔗 «schema»<br/>user_role"]
    Role["🔧 «schema»<br/>role (admin, user, …)"]
    RolePermissions["🔗 «schema»<br/>role_permissions"]
    Permission["🔧 «schema»<br/>permission<br/>key: ADMIN, VIEW_USERS, …"]
    Endpoint["🏗️ «api»<br/>Endpoint with @Requires…Permission(KEY)"]
    RoleRelation["🔗 «schema»<br/>role_relation<br/>parent → child"]

    %% Path the check follows
    Endpoint -->|"«depends on» key"| Permission
    User -->|"«uses»"| UserRole
    UserRole -->|"«uses»"| Role
    Role -->|"«uses»"| RolePermissions
    RolePermissions -->|"«uses»"| Permission
    %% Stored but ignored by checks
    Role -.->|"«inherits» not followed by checks"| RoleRelation

    classDef table fill:#f8f9fa,stroke:#c92a2a,stroke-width:2px
    classDef api fill:#f8f9fa,stroke:#01579b,stroke-width:3px
    classDef unused fill:none,stroke:#adb5bd,stroke-width:1px,stroke-dasharray:4 4

    class User,UserRole,Role,RolePermissions,Permission table
    class Endpoint api
    class RoleRelation unused
```

## Permission keys

| Key | Allows | Default roles |
| :--- | :--- | :--- |
| `ADMIN` | the admin panel (`/admin/…` pages); full score history and unpublished results on competition pages | admin |
| `BASIC` | nothing at the moment (reserved) | user |
| `VIEW_DASHBOARD` | nothing at the moment (reserved) | admin, user |
| `VIEW_USERS` | list and view users (`GET /v2/user`, `/v2/user/{id}`); view a user's permissions, together with `VIEW_PERMISSIONS` | admin |
| `EDIT_USERS` | create users directly, edit or delete any user, change their roles and passwords | admin |
| `VIEW_SIGNUPS` | list pending signups | admin |
| `ACCEPT_SIGNUPS` | approve or decline signups | admin |
| `VIEW_ROLES` | list and view roles | admin |
| `CREATE_UPDATE_ROLES` | create, edit and delete roles and set their permissions | admin |
| `VIEW_PERMISSIONS` | list and view permissions | admin |
| `CREATE_UPDATE_PERMISSIONS` | create and edit permission entries | admin |
| `VIEW_COMPETITIONS` | look up competitions by name or by competitor. Listing and opening competitions needs no login at all. | admin, user |
| `CREATE_UPDATE_COMPETITIONS` | create, edit and delete competitions, and manage their competitors | admin |
| `VIEW_COMPETITORS` | list and view competitors | admin |
| `CREATE_UPDATE_COMPETITORS` | create, edit and delete competitors | admin |
| `VIEW_SCHOOLS` | list and view schools | admin |
| `CREATE_UPDATE_SCHOOLS` | create, edit and delete schools | admin |
| `VIEW_SCORING_DASHBOARD` | per-criterion results on competition pages, once scores are published | admin, user |
| `MANAGE_SCORING_CRITERIA` | everything about criteria, including viewing them and linking them to competitions | admin |
| `RECORD_SCORING_RESULTS` | nothing at the moment. Points are recorded with the API key, not a user permission ([../app/add_history.md](../app/add_history.md)). | admin |

"Default roles" is what the seed data gives the `admin` and `user` roles on a new database.

## Suggested roles

| Role | Keys |
| :--- | :--- |
| Organiser | `ADMIN`, `VIEW_COMPETITIONS`, `CREATE_UPDATE_COMPETITIONS`, `VIEW_COMPETITORS`, `CREATE_UPDATE_COMPETITORS`, `VIEW_SCHOOLS`, `CREATE_UPDATE_SCHOOLS`, `MANAGE_SCORING_CRITERIA`, `VIEW_SCORING_DASHBOARD` |
| Signup moderator | `ADMIN`, `VIEW_SIGNUPS`, `ACCEPT_SIGNUPS`, `VIEW_SCHOOLS` |
| Viewer | the default `user` role is enough |

Any role that should open the admin panel needs `ADMIN`.

## Rules for roles

- The `user` role cannot be deleted, because every new user is given it.
- A role that is still assigned to users cannot be deleted.

See [deleting-things.md](deleting-things.md) and `.ai/decisions/0010.*`.
