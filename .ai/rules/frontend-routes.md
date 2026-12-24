---
paths:
  - "app/frontend/src/router/**"
  - "app/frontend/src/components/admin/adminNavBar.vue"
  - "app/frontend/src/components/generic/navBar.vue"
  - "app/frontend/src/views/**"
  - "app/frontend/src/App.vue"
  - "app/frontend/src/main.ts"
  - "app/frontend/tests/**"
---

# Routes and menus

Apply [route protection](frontend.md#route-protection) to all routes in `src/router/index.ts`. Load only login and home immediately. Use `component: () => import(...)` for all other current and new routes. This keeps ECharts and admin pages in separate chunks.

## Public and user layouts

- `/login` opens `/login/1` for login and `/login/2` for signup.
- `/` uses the user layout with `navBar` for `/home` (competition dashboard), `/userProfile`, `/competition/:id` and `/competition/:id/score-changes`. For `views/competitionViews/competitionScoreChanges.vue` the backend checks `VIEW_SCORING_HISTORY`.
- Send unknown paths to `notFoundView`.

## Admin layout

Keep admin pages under `/admin/`. In `adminNavBar.vue` add each page to its task group in the single `sections` list (spec 0042). Hide items with `show` when the user lacks the key. Hide empty dropdowns. Highlight the group on all its pages. Include add and edit pages with `alsoActive`.

| Group | Items and paths |
| :--- | :--- |
| Competitions | All competitions (`competitions/`), Criteria (`criteria/`, `new`, `edit/:id`) |
| People | Users and Signup approvals (`users/` with `user`, `user_new`, `user_edit/:id` and `signup`), Schools (`schools`) |
| Access | Roles (`users/` with `role`, `role_new` and `role_edit/:id`), Separation of duties (`separation-of-duties`), API keys (`api-keys`) |
| System | Built-in agent (`builtin-agent`), Audit log (`audit`, `VIEW_AUDIT_LOG`) |

- Use one admin competition list. **View** opens `/competition/:id`. **Edit** opens competition administration. Create at `competition/new`. Redirect `competition/get/:id` to `/competition/:id`. Redirect `competition/edit/:id` and `competition/edit/{competitors,criterias}/:id` to the applicable admin tabs.
- `views/adminViews/roles/sodConstraintsView.vue` requires `VIEW_ROLES` for static and dynamic sets and `MANAGE_SOD_CONSTRAINTS` for changes.
- `views/adminViews/apiKeys/adminApiKeysView.vue` lists all keys with `MANAGE_API_KEYS`.
- `views/adminViews/builtinAgent/builtinAgentView.vue` contains server settings. Show the link only with `MANAGE_BUILTIN_AGENT` and a successful `apiClient.scoring.builtinAgent.server()` response (404 when off).

## Competition administration

`/competition-admin/` requires `requiresAuth` (spec 0030, `decisions/0031.*`). `competitionAdminLayout.vue` uses `adminNavBar` for `ACCESS_ADMIN_PANEL` and `navBar` for users without that permission.

- `''` opens `competitionAdminListView.vue` with `ACCESS_COMPETITION_ADMIN` in any scope. List only permitted competitions. Follow `adminCompetitionsView` layout with client search, status filter, sort, View and Edit only. Send admins to `/admin/competitions`.
- `:id` opens `competitionAdminView.vue` with that key in the competition. Show each tab only with the keys its calls require. Keep the tab in `?tab=` (`details`, `competitors`, `criteria`, `agents`, `setup`).
- **Details** uses `addEditCompetition.vue` with `embedded`. Hide heading, competitor and criteria lists and Go Back. Emit `saved`. **Competitors** uses `editCompetitorsMain.vue` and **Criteria** uses `editCriteriasMain.vue`. Each uses `embedded` to hide the heading and Go Back. See `frontend-competition.md` for **Agents** and **Checks setup**.
- Highlight **Competitions** in `adminNavBar` (`alsoActive`). Without admin panel access, show **Competition admin** in `navBar` for key holders in any competition. Link to `/competition-admin`.
