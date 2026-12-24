---
paths:
  - "app/frontend/**"
---

# Frontend (Vue 3, TypeScript and Vite)

Use `<script setup lang="ts">` in each `.vue` file. Keep `tsconfig.json` `strict` with `noUnusedLocals` and `noUnusedParameters`. Map `@/*` to `src/*`. Use vue-router 5, Pinia 4, axios, ECharts 6, vue-echarts, VueUse 15, vue-spinner and Vite 8.

Use Bootstrap 5 and bootstrap-icons on plain elements. Do not use a component library. PrimeVue 5 requires a license key (`decisions/0021.*`). Follow the [version policy](../../docs/contributing.md#updating-dependencies) for TypeScript updates. VueUse 15 `useNow` has no `interval` option. Pass `scheduler: (tick) => useIntervalFn(tick, ms)`.

Read each applicable rule. Do this for shared services, components and tests too.

- `frontend-routes.md` for navigation, page layout and menus
- `frontend-accounts.md` for roles, users, competitor links and API keys
- `frontend-competition.md` for competition pages, criteria, scores, checks and agents

## Commands

```bash
npm run dev            # vite --port 3000 --host 0.0.0.0
npm run build          # vue-tsc --noEmit && vite build: type errors fail the build
npm run type-check     # vue-tsc --noEmit only (currently 0 errors; keep it that way)
npm run generate:api   # openapi-typescript <VITE_APP_BASE_URL or http://localhost:8080>/<API_DOCS_ENDPOINT or api-docs> -> src/services/api-types.d.ts
```

For role, permission or route changes, run the [permission and role checks](../../docs/contributing.md#permission-and-role-checks).

`generate:api` requires a running backend. Use defaults with local `spring-boot:run`. For the dev Docker stack, run `VITE_APP_BASE_URL=http://localhost:3000 npm run generate:api`. If the stack sets `API_DOCS_ENDPOINT`, export the same path.

Vite reads `.env` from `app/frontend/` (`envDir: '.'`). See [Docker configuration](../../docs/operations/configuration.md). For standalone `npm run dev`, set `VITE_APP_BASE_URL` and `VITE_APP_API_ENDPOINT` in `app/frontend/.env` for your backend. CORS permits `http://localhost:3000`.

## API calls

- Always use `apiClient`. `src/services/http.ts` creates axios instance `api` with `baseURL = VITE_APP_BASE_URL + VITE_APP_API_ENDPOINT` (normalized slashes) and `withCredentials: true`.
- Use only `/v2/...`, `/login-user`, `/logout` and `/health`. For a new endpoint, change the backend first. Regenerate `src/services/api-types.d.ts` with `openapi-typescript`. Do not edit it manually. Add a type alias and method to `src/services/api.ts` before use.
- That file exports aliases (`export type CompetitionResponse = components['schemas']['CompetitionResponse']`) and `PagedResponse<T>` / `PageParams` (`search`, `page`, `size`, `sort`, `status`).
- Group methods by area. Use `auth`, `users`, `schools`, `competitions` (with archive, unarchive, deleted and restore), `competitors`, `roles`, `sodConstraints`, `audit`, `apiKeys`, `permissions` and `health`. Scoring includes `scoring.dashboard`, `scoring.criteria`, `scoring.history` (spec 0024), `scoring.checks`, `scoring.agents` (spec 0023) and `scoring.builtinAgent` (spec 0042).
- Methods return `Promise<ApiResponse<T>>` (`{ success: true, data } | { success: false, error: ApiError }`). HTTP errors do not throw. `unwrap` fills `error.error` and `error.message` even for network failures and non-JSON responses such as nginx 502.
- Check `error.status` for HTTP status. It is absent without a response. Only the scoped competition list skips a 404 for an assigned competition that no longer exists.

Always check `response.success` before you show success. A 403/409 is a failure. Test `success` directly or use a helper. Keep the page message. Add the server message on a new line (spec 0033).

```ts
const res = await apiClient.competitions.details(id)
if (!res.success) { showAlert("Couldn't load the competition.\n" + res.error.message, 'danger', 9000); return }
competition.value = res.data
```

In a `try` block, use `dataOrThrow(res)` for data or `ensureOk(res)` to narrow `res`. Each throws an `Error` with the server message on failure.

```ts
try {
  competition.value = dataOrThrow(await apiClient.competitions.details(id))
} catch (e) {
  showAlert("Couldn't load the competition.\n" + errorMessage(e), 'danger', 9000)
}
```

## Auth and permissions

- The backend session cookie determines login. Pinia `src/stores/userStore.ts` keeps `id`, `username`, `roles`, `permissions`, `personal_data` and `competitionPermissions`. `id === 0` means logged out. `isAuthenticated` uses `id !== 0`.
- Use `PermissionKey` from `src/utils/permissions.ts` (`UserProfileResponse['permissions'][number]`, generated `PermissionCode` names) in store checks, route metadata and `can(key)`. Incorrect names fail `npm run build`. Regenerate types before use of new keys.
- `hasPrivilege(key, competitionId?)` checks backend keys such as `'ACCESS_ADMIN_PANEL'` and `'VIEW_USERS'`. Pass the competition ID for each competition operation. Use `competitionPermissions[id]` when present (competition roles such as `judge` or conflict exclusions). If absent, use global `permissions`. `hasPrivilegeInAnyScope(key)` accepts global or competition access, for example to create an API key.
- Use `GET /v2/user/me/session` (`applySession`) for the two permission sets. Do not overwrite them with profile keys from `/v2/user/auth` or `/v2/user/{id}` (`userProfileView`). Profiles omit competition keys and include inactive roles.
- Bind `components/generic/roleSwitcher.vue` to confirmed `switchableRoles` and `activeRoleIds`, even on failure. On success, call `refreshAfterRoleChange()` once to reload the session in the current tab and all other tabs. A delayed PUT response can be obsolete. Reload the competition admin list on permission changes. Discard old responses. Remount history and checks when access changes to prevent stale data.
- `src/composables/useAuthRehydrate.ts` runs `ensureAuthRehydrated({ force? })` once and combines concurrent calls. Call `GET /v2/user/auth`, then get session keys. Fill or clear the store. On session failure keep the user, call `clearSessionPermissions` and show a persistent alert. Do not substitute profile keys. `main.ts` waits before mount and `globalAlert.vue` shows earlier alerts.
- With a user in the store, a 401 indicates session expiry or termination (spec 0016). Exclude `/login-user` and `/logout`. The `http.ts` interceptor calls the `onUnauthorized` handler from `main.ts`. Clear the store and go to `/login?redirect=<page>`. The original request fails.
- `components/login/LoginPage.vue` calls `apiClient.auth.login` (form-urlencoded POST to `/login-user`), then reloads authentication. Logout calls `apiClient.auth.logout()` and clears the store.
- `App.vue` calls `apiClient.health()` every 2 s. If "Loading backend" continues without a response, check `VITE_APP_API_ENDPOINT` for `api/` (see `deployment.md`).

## Route protection

- Use `declare module 'vue-router'` for `requiresAuth?: boolean`, `requiresPrivilege?: PermissionKey` (global), `requiresPrivilegeInAnyScope?: PermissionKey` (global or any competition) and `requiresCompetitionPrivilege?: PermissionKey` (`route.params.id`).
- After login, accept `?redirect=` only for internal paths that start with a single `/`. Reject paths that start with `//`.
- `beforeEach` restores authentication as necessary. Send anonymous users to `/login?redirect=<path>`. For any missing privilege on any matched parent or child, go to `/?forbidden=1`. Check `to.matched` because child values replace parent keys in `to.meta`.
- `src/router/access.ts` checks all matched records on navigation and in `App.vue` after permission changes. Hide denied views before redirect.
- All `/admin/` children inherit `meta: { requiresPrivilege: 'ACCESS_ADMIN_PANEL' }`. For finer access use `requiresPrivilege: 'VIEW_USERS'` on routes or `userStore.hasPrivilege('...')` on buttons. Enforce the same [keys](../../docs/admin/users-roles-permissions.md) on the backend. Update [admin procedures](../../docs/admin/running-a-competition.md) for screen or field changes.
- In setup call `useRouter()` / `useRoute()` once. Do not use `import router from '@/router'`. Read `route.params.id`. If it can change on the same route, `watch` it (`competitionShow.vue`). `onMounted` alone will miss changes.

## User interface

- Put pages and route shells in `views/`. Newer admin pages contain their logic (`adminCriteriasView`, `editRolesView`, `adminCompetitionsView`). Reuse parts from `components/admin/…` and `components/generic/…`.
- Enable full set replacement only after successful load. A replacement after a failed load can remove all assignments or permissions.
- Use `components/generic/table/DataTable.vue` for data tables (Bootstrap shaded header, hover, middle alignment, horizontal scroll). Use `small` only for nested tables and the check grid. Use `bordered` for the grid. Use `SortHeader.vue` (`field`, `sort-field`, `sort-dir`, `@sort`).
- Put actions last in an unlabeled `text-end text-nowrap` column. Use a `text-muted` row for empty lists. Do not use bordered `div.row` lists. Only script help in `checksSetup.vue` uses a plain `<table>`.
- Pass `apiClient.<x>.list` to `src/composables/usePagedList.ts`. Use `items`, `search` + `onSearchInput` (300 ms debounce), `page` / `goToPage`, `pageSize`, `sortField` / `sortDir` / `setSort`, `isLoading`, `error` and `load`. Call `load()` in `onMounted`. Use `components/generic/PaginationControls.vue`. For complete lists use `src/composables/useClientPaging.ts` (`pageItems` and the same paging fields).
- `App.vue` renders one `components/generic/globalAlert.vue` so messages survive component removal, list reloads under `v-if="isLoading"` and route changes. Use `import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'` and `showAlert(message, type, timeout = 3000)`. Use plain text (`white-space: pre-line`) and `\n`. HTML with user data caused stored XSS (`decisions/0006.*`). Errors normally use `'danger', 9000`. Timeout `0` keeps the alert visible.
- In `catch` use `errorMessage(e)` from `src/utils/errors.ts`. `'Error: ' + e` duplicates "Error:".
- Do not insert raw API data in HTML. Vue escapes `{{ }}`. For `v-html` and library hooks such as ECharts tooltip `formatter`, use `escapeHtml` from `src/utils/html.ts`.
- Use `src/utils/format.ts` (spec 0033). Do not use component formatters or `toLocale*String`. Only the `competitionChartResults.vue` time axis and tooltip are exceptions.
- Use `formatDateTime` (`dd/MM/yyyy HH:mm`) for competition times, key expiry, last poll, signups, deletion and purge. Use `formatDateTimeSeconds` (`dd/MM/yyyy HH:mm:ss`) for history, score changes, check runs and audit. Use `formatDate` (`dd/MM/yyyy`) for archive badges, assignments and last key use. Use `formatScore` for scores. Dates use `DateTime.fromISO(iso, { zone: 'utc' }).toLocal()`. Show `—` for missing values.
- Use the single `components/generic/ConfirmDialog.vue` in `App.vue` through `src/composables/useConfirm.ts`. Use `if (!(await confirm({ title, message, confirmLabel, variant: 'danger' }))) return`. `ask({ …, inputLabel, mustEqual?, maxLength? })` returns the input text or `null` on cancellation. Use `mustEqual` for a typed name. Do not use `window.confirm` or `prompt`.
- Reserve Bootstrap modals for forms and information. In `v-for` use unique IDs (`'editCompetitor' + id`). `data-bs-target="#id"` opens the first match. The single confirmation dialog needs no row IDs.
- Use `src/composables/useCopyText.ts` (VueUse `useClipboard` with a fallback for plain HTTP). Do not store a secret in Pinia or elsewhere.
- Keep `APP_VERSION = 'devel-build'` and `COPYRIGHT_HEADER` in `src/config.ts`. Preserve camelCase, PascalCase and existing spellings (`CriteriaTabel.vue`, `EditCriterias/`, `singupApproveView.vue`) unless the task requires a rename.
