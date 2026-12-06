---
paths:
  - "app/frontend/**"
  - "docs/admin/**"
  - "docs/judge/**"
---

# Frontend (Vue 3 + TypeScript + Vite)

Every `.vue` file uses `<script setup lang="ts">`. `tsconfig.json` is `strict` with `noUnusedLocals` and `noUnusedParameters`, and `@/*` → `src/*`. Libraries: vue-router 4, **Pinia** (state), axios, **PrimeVue 4** (Aura theme; used for some inputs and buttons) on top of **Bootstrap 5** + bootstrap-icons (layout and most styling), **ECharts via vue-echarts** (the score chart), vue-spinner.

## Commands

```bash
npm run dev            # vite --port 3000 --host 0.0.0.0
npm run build          # vue-tsc --noEmit && vite build: type errors fail the build
npm run type-check     # vue-tsc --noEmit only (currently 0 errors; keep it that way)
npm run generate:api   # openapi-typescript <VITE_APP_BASE_URL or http://localhost:8080>/<API_DOCS_ENDPOINT or api-docs> -> src/services/api-types.d.ts
```

`generate:api` needs a running backend. Against a local `spring-boot:run` the defaults work. Against the dev Docker stack, use `VITE_APP_BASE_URL=http://localhost npm run generate:api` (nginx proxies `/api-docs`).

Vite reads `.env` from `app/frontend/` (`envDir: '.'`). The Docker images copy `app/.env` there. For a standalone `npm run dev`, create `app/frontend/.env` with `VITE_APP_BASE_URL` / `VITE_APP_API_ENDPOINT` pointing at your backend. The backend's CORS already allows `http://localhost:3000`.

## API layer — always go through `apiClient`

- `src/services/http.ts` creates an axios instance `api` with `baseURL = VITE_APP_BASE_URL + VITE_APP_API_ENDPOINT` (slashes normalised) and `withCredentials: true`.
- `src/services/api-types.d.ts` is **generated** by `openapi-typescript` from the backend. Never edit it by hand; regenerate it.
- `src/services/api.ts`:
  - re-exports the schema types under friendly names (`export type CompetitionResponse = components['schemas']['CompetitionResponse']`)
  - defines `PagedResponse<T>` / `PageParams` (`search`, `page`, `size`, `sort`, `status`)
  - exposes `apiClient`, which is grouped by area: `auth`, `users`, `schools`, `competitions`, `competitors`, `scoring.dashboard`, `scoring.criteria`, `roles`, `permissions`, `health`
  - every method returns `Promise<ApiResponse<T>>`, a discriminated union `{ success: true, data } | { success: false, error: ApiError }`. Methods **never throw** on HTTP errors, and `unwrap` always fills `error.error` and `error.message` (also for network errors and non-JSON bodies such as nginx's 502 page).
  - **Always check `response.success`** before showing success; ignoring the result shows "success" on a 403/409.
- Calling pattern in components:

  ```ts
  const res = await apiClient.competitions.details(id)
  if (!res.success) { showAlert('...' + (res.error?.message ?? ''), 'danger', 9000); return }
  competition.value = res.data
  ```

- All calls target the **`/v2/...` hex endpoints** (plus `/login-user`, `/logout` and `/health`). To add an endpoint: change the backend, regenerate the types, add a type alias and a method to `apiClient`, then use it.

## Auth and permissions

- The backend session cookie is the source of truth. The client keeps a copy of the user in the **Pinia store** `src/stores/userStore.ts` (`id`, `username`, `roles`, `permissions`, `personal_data`). `id === 0` means "not logged in".
  - `isAuthenticated` is true when `id !== 0`.
  - `hasPrivilege(key)` returns true if `permissions` contains that **permission key** (`'ADMIN'`, `'VIEW_USERS'`, …; the same names as the backend `PermissionCode`).
- `src/composables/useAuthRehydrate.ts`: `ensureAuthRehydrated({ force? })` calls `GET /v2/user/auth` once, de-duplicates concurrent calls, and fills or clears the store. `main.ts` awaits it **before mounting the app**.
- Login (`components/login/LoginPage.vue`) calls `apiClient.auth.login`, which posts form-urlencoded data to `/login-user`, then re-hydrates. Logout calls `apiClient.auth.logout()` and clears the store.
- `App.vue` polls `apiClient.health()` every 2 s and shows "Loading backend" until it gets a response. If it never stops, check `VITE_APP_API_ENDPOINT` is `api/` (see deployment.md).

## Routing (`src/router/index.ts`)

- Typed route meta (declared with `declare module 'vue-router'`): `requiresAuth?: boolean` and `requiresPrivilege?: string`.
- Only the login and home pages are imported eagerly; every other route uses `component: () => import(...)` so ECharts and admin pages are separate chunks. Add new routes the same way.
- Login returns to `?redirect=` only when it is an internal path (starts with `/`, not `//`).
- The global `beforeEach` guard re-hydrates auth if needed. Unauthenticated users go to `/login?redirect=<path>`; users missing `requiresPrivilege` go to `/?forbidden=1`.
- The `/admin/` tree has `meta: { requiresPrivilege: 'ADMIN' }`, and its children inherit it. To gate a page or button on a finer permission, use `requiresPrivilege: 'VIEW_USERS'` on the route or `userStore.hasPrivilege('...')` in the template. The backend enforces the same keys anyway. What each key allows is in `docs/admin/users-roles-permissions.md`. Screen names and flows that admins follow are described in `docs/admin/running-a-competition.md`; update it when you rename or move admin screens or fields.
- Layout trees:
  - `/login` → `/login/1` login, `/login/2` signup
  - `/` (user layout, `navBar`) → `/home` (competition dashboard), `/userProfile`, `/competition/:id`
  - `/admin/` (`adminNavBar`):
    - `competitions/`, `competition/{get,edit,edit/competitors,edit/criterias}/:id`, `competition/new`
    - `schools`
    - `criteria/` (list, `new`, `edit/:id`)
    - `users/`: `user`, `user_new`, `user_edit/:id`, `role`, `role_new`, `role_edit/:id`, `signup`
  - any other path → `notFoundView`

## Structure and UI conventions

- `views/` holds route shells and whole pages (newer admin pages like `adminCriteriasView`, `editRolesView` and `adminCompetitionsView` contain their logic directly). `components/admin/…` and `components/generic/…` hold reusable pieces. `components/generic/competitions/competitionShow.vue` is shared by the user and admin competition routes.
- **Paged tables** use `src/composables/usePagedList.ts`: pass it an `apiClient.<x>.list` function and it gives you `items`, `search` + `onSearchInput` (300 ms debounce), `page` / `goToPage`, `pageSize`, `sortField` / `sortDir` / `setSort`, `isLoading`, `error`, `load`. Render the pager with `components/generic/PaginationControls.vue`. Call `load()` in `onMounted`.
- **Live refresh** (dashboard and chart) uses `useAutoRefresh(callback, intervalRef, enabledRef)`.
- **Alerts:** there is one app-wide alert, `components/generic/globalAlert.vue`, rendered in `App.vue`. Components call it with `import { showGlobalAlert as showAlert } from '@/composables/useGlobalAlert'` and `showAlert(message, type, timeout = 3000)`. Because the alert doesn't live inside the calling component, it stays visible when that component is unmounted right after (a list reloading behind `v-if="isLoading"`, a route change). A per-component alert lost those messages. The alert renders **plain text** (`white-space: pre-line`): use `\n` for line breaks, never HTML. Messages often contain user data (usernames, names, server errors), so rendering them as HTML was a stored-XSS hole (see `decisions/0006.*`). Errors usually use `'danger', 9000`. Timeout `0` keeps the alert on screen.
- In `catch` blocks show `errorMessage(e)` from `src/utils/errors.ts`, not `'Error: ' + e` (that prints "Error: Error: …").
- **Never put API data into HTML strings.** Vue templates escape `{{ }}`, but `v-html` and library HTML hooks (ECharts tooltip `formatter`) do not; escape with `escapeHtml` from `src/utils/html.ts`.
- **Bootstrap modals inside `v-for` need unique ids** (e.g. `'deleteCompetitor' + id`): `data-bs-target="#id"` opens the first element with that id, so a shared id makes every row act on the first row.
- Pages read `route.params.id`; if the same route can be revisited with another id, `watch` the param (see `competitionShow.vue`) instead of loading only in `onMounted`.
- Use `useRouter()` / `useRoute()` in components (once, in setup), not `import router from '@/router'`.
- The competition page (`components/generic/competitions/competitionShow.vue`) fetches the dashboard history once and passes `results` to the chart and table, which only render. Auto refresh uses `useAutoRefresh`, which starts immediately when enabled.
  - The table's expandable rows (`competitorCriteriaResults.vue`) are the one exception: each open row loads `GET …/criteria/competitor/{id}` itself, and reloads when `competitionShow` bumps `refreshKey` after a successful history load.
  - `competitionShow` offers the rows only when the call will succeed (`VIEW_SCORING_DASHBOARD`, and `publish_scores` or `ADMIN`), so viewers never see a 403.
- App constants (`APP_VERSION = 'devel-build'`, `COPYRIGHT_HEADER`) live in `src/config.ts`.
- File names are mostly camelCase, with some PascalCase and some odd but existing spellings (`CriteriaTabel.vue`, `EditCriterias/`, `singupApproveView.vue`). Keep names as they are unless the task is renaming.
