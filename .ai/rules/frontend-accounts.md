---
paths:
  - "app/frontend/src/components/admin/users/**"
  - "app/frontend/src/components/admin/competitions/EditCompetitors/**"
  - "app/frontend/src/components/generic/userEdit/**"
  - "app/frontend/src/components/generic/apiKeys/**"
  - "app/frontend/src/components/generic/OneTimeSecret.vue"
  - "app/frontend/src/components/generic/roleSwitcher.vue"
  - "app/frontend/src/views/adminViews/Users/**"
  - "app/frontend/src/views/adminViews/roles/**"
  - "app/frontend/src/views/adminViews/apiKeys/**"
  - "app/frontend/src/views/userViews/userProfileView.vue"
  - "app/frontend/src/utils/permissions.ts"
  - "app/frontend/src/stores/**"
  - "app/frontend/tests/**"
---

# Account and role forms

Follow [session checks](frontend.md#auth-and-permissions) and the [permission table](../../docs/admin/users-roles-permissions.md).

## Roles and users

- Before a full replacement, require a successful load (`assignmentsLoaded`, `roleLoaded`, `hierarchyLoaded`). This applies to user assignments, role permissions, details and inheritance. An empty list after failure can remove all entries.
- `addRoleView` and `editRolesView` group permissions by object type through `src/utils/permissions.ts`. Set `assignable_scope` with `roleScopeOptions`. For competition scope, dim non-scopable keys and prevent their addition (`allowedInScope`).
- In `editRolesView` change **Inherits** with `apiClient.roles.setJuniors`. List the roles that inherit this role. Mark permissions that come only from inheritance (`roles.permissions(id, true)`). List assigned users with `VIEW_USERS`. Give system roles (`is_system`) a badge. Prevent renaming and hide Delete.
- In `components/generic/userEdit/userProfile.vue` require `ASSIGN_ROLES`, `VIEW_ROLES` and `VIEW_USERS` for role changes. Load all current assignments, including competition assignments. Use checkboxes for global roles. For competition roles, show a list and a role and competition selector. Identify each grantor.
- Load schools and send `school_id` only with active `VIEW_SCHOOLS`. Check again after role changes. Show backend refusals for escalation, self-assignment and lockout in the alert.
- With `MANAGE_USERS` show **Can log in with a password**. Send `login_enabled` only if the loaded user includes that field (admin page).

## Competitor links

In `EditCompetitors/addEditCompetitor.vue`, show `apiClient.competitors.linkPreview` and get confirmation before linking (spec 0034). With `VIEW_USERS` show **Possible user** hints from `possibleUsers` and offer **Link**. For linked competitors, prevent name and email edits and offer **Unlink**. In `competitorTable.vue` show the linked username on a badge. In `userProfile.vue` show **Competes as** with `VIEW_COMPETITORS` (`competitors.linkedTo`).

## API keys

Use `components/generic/apiKeys/apiKeysCard.vue` to list, create and revoke keys for one user. In `userProfile.vue` omit `userId` for your own profile (`/v2/user/me/api-keys`). Creation requires `RECORD_SCORING_RESULTS`. For another user require `MANAGE_API_KEYS`.

Show the secret only once in `components/generic/OneTimeSecret.vue`. Include the warning, a read-only field with automatic selection, **Copy** and **I have saved it**. Do not store the secret.
