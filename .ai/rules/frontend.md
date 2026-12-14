---
paths:
  - "app/frontend/**"
  - "docs/admin/**"
  - "docs/judge/**"
---

# Frontend (Vue 3 + TypeScript + Vite)

Every `.vue` file uses `<script setup lang="ts">`. `tsconfig.json` is `strict` with `noUnusedLocals` and `noUnusedParameters`, and `@/*` → `src/*`. Libraries: vue-router 5, **Pinia 4** (state), axios, **Bootstrap 5** + bootstrap-icons (layout and all styling), **ECharts 6 via vue-echarts** (the score chart), VueUse 15, vue-spinner, built with Vite 8. There is no component library: PrimeVue was removed because version 5 needs a commercial licence (`decisions/0021.*`); use Bootstrap classes on plain elements. TypeScript stays on 5.9: `openapi-typescript` 7 needs 5.x and `vue-tsc` can't drive TypeScript 7, so Dependabot ignores TypeScript majors. VueUse 15's `useNow` has no `interval` option; pass `scheduler: (tick) => useIntervalFn(tick, ms)`.

## Commands

```bash
npm run dev            # vite --port 3000 --host 0.0.0.0
npm run build          # vue-tsc --noEmit && vite build: type errors fail the build
npm run type-check     # vue-tsc --noEmit only (currently 0 errors; keep it that way)
npm run generate:api   # openapi-typescript <VITE_APP_BASE_URL or http://localhost:8080>/<API_DOCS_ENDPOINT or api-docs> -> src/services/api-types.d.ts
```

`generate:api` needs a running backend. Against a local `spring-boot:run` the defaults work. Against the dev Docker stack, use `VITE_APP_BASE_URL=http://localhost:3000 npm run generate:api` (nginx proxies `/api-docs`).

Vite reads `.env` from `app/frontend/` (`envDir: '.'`). The Docker images copy `app/.env` there. For a standalone `npm run dev`, create `app/frontend/.env` with `VITE_APP_BASE_URL` / `VITE_APP_API_ENDPOINT` pointing at your backend. The backend's CORS already allows `http://localhost:3000`.

## API layer — always go through `apiClient`

- `src/services/http.ts` creates an axios instance `api` with `baseURL = VITE_APP_BASE_URL + VITE_APP_API_ENDPOINT` (slashes normalised) and `withCredentials: true`.
- `src/services/api-types.d.ts` is **generated** by `openapi-typescript` from the backend. Never edit it by hand; regenerate it.
- `src/services/api.ts`:
  - re-exports the schema types under friendly names (`export type CompetitionResponse = components['schemas']['CompetitionResponse']`)
  - defines `PagedResponse<T>` / `PageParams` (`search`, `page`, `size`, `sort`, `status`)
  - exposes `apiClient`, which is grouped by area: `auth`, `users`, `schools`, `competitions` (also archive, unarchive, deleted, restore), `competitors`, `scoring.dashboard`, `scoring.criteria`, `scoring.history` (spec 0024), `scoring.checks` and `scoring.agents` (spec 0023), `roles`, `sodConstraints`, `audit`, `apiKeys`, `permissions`, `health`
  - every method returns `Promise<ApiResponse<T>>`, a discriminated union `{ success: true, data } | { success: false, error: ApiError }`. Methods **never throw** on HTTP errors, and `unwrap` always fills `error.error` and `error.message` (also for network errors and non-JSON bodies such as nginx's 502 page).
  - **Always check `response.success`** before showing success; ignoring the result shows "success" on a 403/409.
- Calling pattern in components (spec 0033). Either branch on `success` and show the server's message:

  ```ts
  const res = await apiClient.competitions.details(id)
  if (!res.success) { showAlert("Couldn't load the competition.\n" + res.error.message, 'danger', 9000); return }
  competition.value = res.data
  ```

  or, inside a `try`, let `dataOrThrow(res)` return the data (or `ensureOk(res)` narrow `res`) and throw an `Error` with the server's message, which the `catch` shows with `errorMessage(e)`:

  ```ts
  try {
    competition.value = dataOrThrow(await apiClient.competitions.details(id))
  } catch (e) {
    showAlert("Couldn't load the competition.\n" + errorMessage(e), 'danger', 9000)
  }
  ```

  The alert keeps the page's own text and adds the server's message on a new line; never replace it with a fixed text.

- All calls target the **`/v2/...` hex endpoints** (plus `/login-user`, `/logout` and `/health`). To add an endpoint: change the backend, regenerate the types, add a type alias and a method to `apiClient`, then use it.

## Auth and permissions

- The backend session cookie is the source of truth. The client keeps a copy of the user in the **Pinia store** `src/stores/userStore.ts` (`id`, `username`, `roles`, `permissions`, `personal_data`, `competitionPermissions`). `id === 0` means "not logged in".
  - `isAuthenticated` is true when `id !== 0`.
  - Permission keys are typed: `PermissionKey` from `src/utils/permissions.ts` (`UserProfileResponse['permissions'][number]`, the generated list of `PermissionCode` names). The store's checks, the route meta and the components' `can(key)` helpers take it, so a misspelt key fails `npm run build`. After adding a key in the backend, regenerate the types before using it.
  - `hasPrivilege(key, competitionId?)` returns true if the user holds that **permission key** (`'ACCESS_ADMIN_PANEL'`, `'VIEW_USERS'`, …; the same names as the backend `PermissionCode`). Pass the competition id for anything that belongs to one competition: then `competitionPermissions[id]` is used when present (a competition role such as `judge`, or the conflict-of-interest rule), else the global `permissions`.
  - The store's `permissions` and `competitionPermissions` come from `GET /v2/user/me/session` (`applySession`). The profile's `permissions` (`/v2/user/auth`, `/v2/user/{id}`) are the user's global keys from every role they hold: they miss competition keys and count roles switched off in the session, so never overwrite the store's with them (see `userProfileView`).
  - `switchableRoles` / `activeRoleIds`: roles from dynamic separation-of-duties sets; `components/generic/roleSwitcher.vue` in `navBar` switches them (`apiClient.auth.setActiveRoles`) and applies the returned session.
  - `hasPrivilegeInAnyScope(key)` is true if the key is held globally or in any competition (e.g. whether a judge may create an API key at all).
- `src/composables/useAuthRehydrate.ts`: `ensureAuthRehydrated({ force? })` calls `GET /v2/user/auth`, then `GET /v2/user/me/session` for the keys, once, de-duplicates concurrent calls, and fills or clears the store. If the session fails it keeps the user but clears the keys (`clearSessionPermissions`) and shows a lasting alert: never fall back to the profile's keys. `main.ts` awaits it **before mounting the app**; `globalAlert.vue` shows an alert raised before it mounted.
- **A 401** from any call but `/login-user` and `/logout` while the store holds a user means the server ended the session (spec 0016) or it expired: `http.ts`'s response interceptor calls the handler `main.ts` registers with `onUnauthorized`, which clears the store and goes to `/login?redirect=<page>`. The call still fails as usual.
- Login (`components/login/LoginPage.vue`) calls `apiClient.auth.login`, which posts form-urlencoded data to `/login-user`, then re-hydrates. Logout calls `apiClient.auth.logout()` and clears the store.
- `App.vue` polls `apiClient.health()` every 2 s and shows "Loading backend" until it gets a response. If it never stops, check `VITE_APP_API_ENDPOINT` is `api/` (see deployment.md).

## Routing (`src/router/index.ts`)

- Typed route meta (declared with `declare module 'vue-router'`): `requiresAuth?: boolean`, `requiresPrivilege?: PermissionKey` (global), `requiresPrivilegeInAnyScope?: PermissionKey` (held globally or in any competition) and `requiresCompetitionPrivilege?: PermissionKey` (held in the competition of `route.params.id`).
- Only the login and home pages are imported eagerly; every other route uses `component: () => import(...)` so ECharts and admin pages are separate chunks. Add new routes the same way.
- Login returns to `?redirect=` only when it is an internal path (starts with `/`, not `//`).
- The global `beforeEach` guard re-hydrates auth if needed. Unauthenticated users go to `/login?redirect=<path>`; users missing any of the three privilege metas of **any matched route** (parent or child) go to `/?forbidden=1`. It checks `to.matched`, not `to.meta`, because a child's meta replaces its parent's key in `to.meta`.
- The `/admin/` tree has `meta: { requiresPrivilege: 'ACCESS_ADMIN_PANEL' }`, and its children inherit it. To gate a page or button on a finer permission, use `requiresPrivilege: 'VIEW_USERS'` on the route or `userStore.hasPrivilege('...')` in the template. The backend enforces the same keys anyway. What each key allows is in `docs/admin/users-roles-permissions.md`. Screen names and flows that admins follow are described in `docs/admin/running-a-competition.md`; update it when you rename or move admin screens or fields.
- Layout trees:
  - `/login` → `/login/1` login, `/login/2` signup
  - `/` (user layout, `navBar`) → `/home` (competition dashboard), `/userProfile`, `/competition/:id`, `/competition/:id/score-changes` (`views/competitionViews/competitionScoreChanges.vue`, `VIEW_SCORING_HISTORY` checked by the backend)
  - `/admin/` (`adminNavBar`):
    - `competitions/` (the admins' one list of competitions; **View** opens `/competition/:id`, **Edit** the competition admin page), `competition/new`; `competition/get/:id` redirects to `/competition/:id`, and `competition/edit/:id` and `competition/edit/{competitors,criterias}/:id` redirect to the competition admin page's tabs
    - `schools`
    - `criteria/` (list, `new`, `edit/:id`)
    - `users/`: `user`, `user_new`, `user_edit/:id`, `role`, `role_new`, `role_edit/:id`, `signup`
    - `audit` (audit log, `VIEW_AUDIT_LOG`)
    - `separation-of-duties` (static and dynamic sets, `VIEW_ROLES`; changing them `MANAGE_SOD_CONSTRAINTS`; `views/adminViews/roles/sodConstraintsView.vue`)
    - `api-keys` (every API key, `MANAGE_API_KEYS`; `views/adminViews/apiKeys/adminApiKeysView.vue`)
  - `/competition-admin/` (`competitionAdminLayout.vue`: `adminNavBar` for users with `ACCESS_ADMIN_PANEL`, the main `navBar` for everyone else; `requiresAuth`, spec 0030, `decisions/0031.*`): `''` lists the competitions where the user holds `ACCESS_COMPETITION_ADMIN` (`competitionAdminListView.vue`, any scope, laid out like `adminCompetitionsView` with search, status filter and sorting done in the browser, View and Edit only; admins are sent to `/admin/competitions` instead), `:id` is the competition admin page (`competitionAdminView.vue`, the key in that competition) with the **Details** (`addEditCompetition.vue` with `embedded`: no heading, competitor and criteria lists or Go Back; emits `saved`), **Competitors** (`editCompetitorsMain.vue`), **Criteria** (`editCriteriasMain.vue`; both with `embedded`, which hides their heading and Go Back), **Agents** and **Checks setup** tabs, each shown only with the keys its calls need; the open tab is `?tab=` (`details`, `competitors`, `criteria`, `agents`, `setup`). `adminNavBar` highlights **Competitions** there; `navBar` shows **Competition admin** → `/competition-admin` to users who hold the key in some competition but have no admin panel.
  - any other path → `notFoundView`

## Structure and UI conventions

- `views/` holds route shells and whole pages (newer admin pages like `adminCriteriasView`, `editRolesView` and `adminCompetitionsView` contain their logic directly). `components/admin/…` and `components/generic/…` hold reusable pieces. `components/generic/competitions/competitionShow.vue` is the competition page (`/competition/:id`), for admins too.
- The role editors (`addRoleView`, `editRolesView`) group permissions by object type with `src/utils/permissions.ts`, and set where the role may be assigned (`assignable_scope`, `roleScopeOptions`); in competition scope, non-scopable permissions are dimmed and can't be added (`allowedInScope`). `editRolesView` also edits the roles it **Inherits** (`apiClient.roles.setJuniors`), lists the roles that inherit it, and badges permissions the role has only through inheritance (`roles.permissions(id, true)`). System roles (`is_system`) show a badge, have no Delete button and can't be renamed. `editRolesView` lists the role's users (with `VIEW_USERS`).
- **Saves that replace a whole set** (a user's role assignments, a role's permissions, details and inherited roles) are offered only after that set loaded (`assignmentsLoaded`, `roleLoaded`, `hierarchyLoaded`): after a failed load they would send an empty list and remove everything.
- The user editor (`components/generic/userEdit/userProfile.vue`) edits roles with `ASSIGN_ROLES`, `VIEW_ROLES` and `VIEW_USERS` (saving replaces every assignment, so it must load the current ones, competition assignments included, first): checkboxes for roles assignable globally, and a list plus a role-and-competition picker for competition assignments. It shows who granted each role. The backend's escalation, self-assignment and lock-out refusals arrive as the alert message. With `MANAGE_USERS` it shows the **Can log in with a password** checkbox (`login_enabled`, sent only when the loaded user has the field, i.e. on the admin page).
- **Competitors and users** (spec 0034): `EditCompetitors/addEditCompetitor.vue` links a competitor to a user only after showing `apiClient.competitors.linkPreview` and a confirm; a linked competitor's name and email are read-only with an **Unlink** button; with `VIEW_USERS` it shows **Possible user** hints from `possibleUsers` and offers **Link**. `competitorTable.vue` badges linked competitors with the username, and `userProfile.vue` lists **Competes as** (`competitors.linkedTo`, with `VIEW_COMPETITORS`).
- **API keys:** `components/generic/apiKeys/apiKeysCard.vue` lists, creates and revokes one user's keys. `userProfile.vue` renders it for your own profile (no `userId`: the `/v2/user/me/api-keys` endpoints; creating needs `RECORD_SCORING_RESULTS`) and, with `MANAGE_API_KEYS`, for another user. The secret is shown once after creating, in `components/generic/OneTimeSecret.vue` (the warning, a read-only field that selects itself, **Copy**, **I have saved it**); never store it in the Pinia store or anywhere else.
- **Criteria forms** (`addCriteriaView`, `editCriteriaView`, `EditCriterias/addEditCriteria.vue`) have the **Manual** checkbox (`is_manual`). `addEditCriteria.vue` edits a copy of the criterion, made again each time the modal opens, so closing it without saving changes nothing. `PUT /v2/scoring/criteria/{id}` replaces every field, so `editCriteriaView` sends back what it loaded (`is_manual`, `expected_result`, `visibility_level`) even where the form doesn't show it.
- **Every table is a `components/generic/table/DataTable.vue`** (a Bootstrap table with a shaded header row, hover, middle alignment, sideways scrolling; `small` only for a table inside another table or the check grid, `bordered` for the check grid). Sortable columns are `SortHeader.vue` cells (`field`, `sort-field`, `sort-dir`, `@sort`). Actions sit in a last, unlabelled `text-end text-nowrap` column; an empty list is a `text-muted` row. Don't build lists from bordered `div.row`s again (the old admin-list look, replaced at the user's request). The only plain `<table>` left is the script help in `checksSetup.vue`, which isn't a data table.
- **Paged tables** use `src/composables/usePagedList.ts`: pass it an `apiClient.<x>.list` function and it gives you `items`, `search` + `onSearchInput` (300 ms debounce), `page` / `goToPage`, `pageSize`, `sortField` / `sortDir` / `setSort`, `isLoading`, `error`, `load`. Render the pager with `components/generic/PaginationControls.vue`. Call `load()` in `onMounted`. A list the backend returns whole (a competition's competitors and criteria, the results, the organisers' competition list) pages in the browser with `src/composables/useClientPaging.ts` (`pageItems` plus the same paging fields). The results table (`competitionResultTabel.vue`) has a **Show all** switch kept in `localStorage` (`arbitaja.results.showAll`) and numbers ranks across pages; `/home` (`allCompetitions.vue`) pages each status section through `GET /v2/competition?status=` (spec 0014).
- **Live refresh** (dashboard and chart) uses `useAutoRefresh(callback, intervalRef, enabledRef)`.
- **Alerts:** there is one app-wide alert, `components/generic/globalAlert.vue`, rendered in `App.vue`. Components call it with `import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'` and `showAlert(message, type, timeout = 3000)`. Because the alert doesn't live inside the calling component, it stays visible when that component is unmounted right after (a list reloading behind `v-if="isLoading"`, a route change). A per-component alert lost those messages. The alert renders **plain text** (`white-space: pre-line`): use `\n` for line breaks, never HTML. Messages often contain user data (usernames, names, server errors), so rendering them as HTML was a stored-XSS hole (see `decisions/0006.*`). Errors usually use `'danger', 9000`. Timeout `0` keeps the alert on screen.
- In `catch` blocks show `errorMessage(e)` from `src/utils/errors.ts`, not `'Error: ' + e` (that prints "Error: Error: …").
- **Dates and numbers** come from `src/utils/format.ts` (spec 0033), never a component's own formatter or `toLocale*String`: `formatDateTime` (`dd/MM/yyyy HH:mm`: competition times, key expiry, agents' last poll, signups, deleted and purge dates), `formatDateTimeSeconds` (`dd/MM/yyyy HH:mm:ss`: score history, score changes, check runs, the audit log), `formatDate` (`dd/MM/yyyy`: archived badge, assignment dates, key last use), and `formatScore`. They parse with `DateTime.fromISO(iso, { zone: 'utc' }).toLocal()` and show `—` for no value. The chart's time axis and tooltip (`competitionChartResults.vue`) are the only exception.
- **Confirmations** use the one dialog, `components/generic/ConfirmDialog.vue` (rendered in `App.vue`), through `src/composables/useConfirm.ts`: `if (!(await confirm({ title, message, confirmLabel, variant: 'danger' }))) return`; `ask({ …, inputLabel, mustEqual?, maxLength? })` adds a text field and returns its text or `null` (a reason; a typed name with `mustEqual`). No `window.confirm` or `prompt`. Bootstrap modals are only for forms and for information.
- Copy to the clipboard with `src/composables/useCopyText.ts` (VueUse `useClipboard`, with the legacy fallback for plain-HTTP setups).
- **Never put API data into HTML strings.** Vue templates escape `{{ }}`, but `v-html` and library HTML hooks (ECharts tooltip `formatter`) do not; escape with `escapeHtml` from `src/utils/html.ts`.
- **Bootstrap modals inside `v-for` need unique ids** (e.g. `'editCompetitor' + id`): `data-bs-target="#id"` opens the first element with that id, so a shared id makes every row act on the first row. Confirmations don't need this: they use the one confirm dialog.
- Pages read `route.params.id`; if the same route can be revisited with another id, `watch` the param (see `competitionShow.vue`) instead of loading only in `onMounted`.
- Use `useRouter()` / `useRoute()` in components (once, in setup), not `import router from '@/router'`.
- The competition page (`components/generic/competitions/competitionShow.vue`) fetches the dashboard history once and passes `results` to the chart and table, which only render. Auto refresh uses `useAutoRefresh`, which starts immediately when enabled, and reloads the competition too, so the score buttons follow publishing and archiving.
  - The table's expandable rows (`competitorCriteriaResults.vue`) are the one exception: each open row loads `GET …/criteria/competitor/{id}` itself, and reloads when `competitionShow` bumps `refreshKey` after a successful history load.
  - The rows show a **Recorded by** column only when the backend filled `recorded_by` (viewers with `VIEW_UNPUBLISHED_RESULTS`); the frontend has no permission logic for it.
  - **Full screen** (spec 0008): VueUse `useFullscreen` on the chart and table wrappers. While full screen, the chart gets `large` (bigger fonts, markers, lines; ECharts `autoresize` follows the new size) and the table wrapper `fs-3`. The auto-refresh controls sit outside both wrappers, so they are hidden there, and refresh keeps running.
  - **Line styles** come from `chartStyles.ts` `seriesStyles(ids)`: 20 colours, 5 markers and 3 dash styles, assigned by each competitor's rank in sorted `competitor_id` order, so a refresh keeps them (spec 0028). Don't go back to colouring by list index.
  - `competitionShow` offers the rows only when the call will succeed (`VIEW_SCORING_RESULTS`, and `publish_scores` or `VIEW_UNPUBLISHED_RESULTS`, both checked **in that competition**), so viewers never see a 403.
- **Below the results table** `competitionShow` offers tabs, each shown only with its key in that competition and loaded with `defineAsyncComponent` when opened:
  - **Score history** (`VIEW_SCORING_HISTORY`, spec 0024): `competitionScoreHistory.vue`, the table with filters, Add score, Correct, Delete, Delete all matching (summary plus typed name; it sends the filter the summary counted, and a filter change closes the summary) and Restore, each button behind its own key, each with an optional reason (shown under the row); **Output** (with `VIEW_SCORING_CHECKS`, `apiClient.scoring.history.output`) opens the check output kept with the score, plain text in `<pre>`; it emits `changed` and the page reloads the results.
  - **Checks** (`VIEW_SCORING_CHECKS`, spec 0023): `checks/competitionChecks.vue` with the run grid (each cell shows the recorded score from the check-runs response's `scores`, filled only with `VIEW_SCORING_HISTORY`, and the agent's points when they differ), the opened run's output (plain text in `<pre>`, never `v-html`; it comes from competitors' machines), Set points (prefilled with the recorded score, sends the `run_id` of the run on screen and a reason; a 409 means a newer run arrived) and Release (`RECORD_SCORING_RESULTS`), and a **Set up checks and agents** link with `ACCESS_COMPETITION_ADMIN`. The opened run stays fixed while refreshes load newer ones (`shownRun`); when a newer run (or a first one) arrives, a notice with **Show the newer run** (**Show the run**) appears and Set points is disabled until it is shown. Never send the latest run's id instead, or the 409 can't fire; after a failed Set points the runs reload.
- **The competition admin page** (`views/competitionAdmin/competitionAdminView.vue`, spec 0030) holds the setup:
  - `checks/checksAgents.vue` (`MANAGE_SCORING_AGENTS`): one form registers and edits an agent (name, interval, concurrency, enabled, allowed addresses, the competitors whose own agent it is); Make default, New key, Close and Reopen agent scoring. The agent key is shown once in `OneTimeSecret.vue`, like `apiKeysCard.vue`. **Configuration** builds the agent's `config.json` in the browser from the checks, target hosts, agent modes and competitors' agents, and shows it in a code block with Copy and Download, with empty SSH logins, never the key.
  - `checks/checksSetup.vue` (`MANAGE_SCORING_CHECKS`): a check's agent select maps to `agent_mode` and `agent_id`; a `local` check's target host is optional; per-interpreter script help and the match-rule help come from `checks/scriptHelp.ts` (placeholders in the template need `v-pre`).
- **Archive, Unarchive and Delete** (spec 0024) are `competitionLifecycleActions.vue` under **Archive or delete** on the competition admin page's Details tab (`competitionAdminView.vue`, which re-creates the form when `archived_at` changes); the competition page shows only an **Archived** badge. Delete asks for the typed competition name. **Admin → Competitions** has a **Deleted** tab with `RESTORE_COMPETITIONS` (`adminCompetitionsView.vue`).
- The competition form (`components/admin/competitions/addEditCompetition.vue`, the new-competition page and the Details tab of the competition admin page; saving a new one opens that page) warns, with `VIEW_SCORING_CHECKS`, that publishing stops agent scoring while it is open (`decisions/0028.*`). It lists every user as organizer with `VIEW_USERS` (the field grants nothing; without it the organizer stays as loaded) and, with `ASSIGN_ROLES` and `VIEW_ROLES`, offers **Make this person the organiser**, which posts an `organiser` assignment for the competition after a successful save. When an edit moves the start or end time, it first calls `apiClient.competitions.scoresOutside` and asks **Save anyway** through `confirm` if scores would fall outside the new times (spec 0027).
- App constants (`APP_VERSION = 'devel-build'`, `COPYRIGHT_HEADER`) live in `src/config.ts`.
- File names are mostly camelCase, with some PascalCase and some odd but existing spellings (`CriteriaTabel.vue`, `EditCriterias/`, `singupApproveView.vue`). Keep names as they are unless the task is renaming.
