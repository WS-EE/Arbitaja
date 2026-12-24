---
paths:
  - "app/frontend/src/components/admin/competitions/**"
  - "app/frontend/src/components/generic/competitions/**"
  - "app/frontend/src/views/competitionAdmin/**"
  - "app/frontend/src/views/competitionViews/**"
  - "app/frontend/src/views/adminViews/competitions/**"
  - "app/frontend/src/views/adminViews/criterias/**"
  - "app/frontend/src/views/adminViews/builtinAgent/**"
  - "app/frontend/src/views/userViews/homeView.vue"
  - "app/frontend/src/composables/confirmCompetitionDeletion.ts"
  - "app/frontend/src/composables/useAutoRefresh.ts"
  - "app/frontend/tests/competitionAdmin.mjs"
---

# Competition screens

See [competition administration](../../docs/admin/running-a-competition.md), [judge actions](../../docs/judge/recording-points.md) and [session checks](frontend.md#auth-and-permissions).

## Results

- `components/generic/competitions/competitionShow.vue` serves `/competition/:id` for admins and all other users. Fetch history once for each update. Pass `results` to the chart and table for display. Use `useAutoRefresh(callback, intervalRef, enabledRef)` for the dashboard and chart. When enabled, `useAutoRefresh` starts immediately. Reload the competition too so score buttons follow publication and archive.
- Only expanded rows (`competitorCriteriaResults.vue`) fetch `GET …/criteria/competitor/{id}` separately. Reload each open row when `competitionShow` increases `refreshKey` after a successful history load.
- Before you show rows, require `VIEW_SCORING_RESULTS` and one of `publish_scores` or `VIEW_UNPUBLISHED_RESULTS` in that competition. This prevents a 403. Show **Recorded by** only when the backend fills `recorded_by` for `VIEW_UNPUBLISHED_RESULTS`. Do not duplicate its permission logic.
- Use browser pagination for results, a competition's competitors and criteria, and each organizer's list of competitions. `competitionResultTabel.vue` stores **Show all** in `localStorage` (`arbitaja.results.showAll`). Continue ranks across pages. On `/home`, `allCompetitions.vue` pages each status separately with `GET /v2/competition?status=` (spec 0014).
- Use VueUse `useFullscreen` on chart and table wrappers (spec 0008). In full screen, give the chart `large` for larger fonts, markers and lines. Use ECharts `autoresize` and table wrapper `fs-3`. Keep refresh controls outside the chart and table wrappers. Refresh continues while the controls are hidden.
- Use `seriesStyles(ids)` from `chartStyles.ts` (20 colors, 5 markers and 3 dash styles, spec 0028). Assign by rank in sorted `competitor_id` order for stable styles across refreshes. ECharts selects legend entries by series name. Use the competitor ID as the series key and table row key. Format the legend and tooltip with the public display label (`decisions/0007.*`).

## Score history and checks

Below the results, `competitionShow` shows tabs by competition key. Load each with `defineAsyncComponent` when it opens.

- **Score history** requires `VIEW_SCORING_HISTORY` (spec 0024). `competitionScoreHistory.vue` has filters, Add score, Correct, Delete, Delete all matching and Restore. Check each button's key. Permit Add score only during the competition while scores are unpublished. Let users give a reason for each action. Show the reason below the row.
- Emit `changed` after each change so the page reloads results.
- For bulk deletion, require the summary and typed name. Send the filter from the count. Close the summary if the filter changes.
- **Output** also requires `VIEW_SCORING_CHECKS`. Use `apiClient.scoring.history.output` for the output with the score. Show plain text in `<pre>`.
- **Checks** requires `VIEW_SCORING_CHECKS` (spec 0023). In `checks/competitionChecks.vue`, show recorded `scores` from check runs in each grid cell only with `VIEW_SCORING_HISTORY`. Show agent points when they differ. Run output comes from competitor machines. Use plain text in `<pre>`. Do not use `v-html`.
- Require `RECORD_SCORING_RESULTS` for Set points and Release. For Set points, prefill the recorded score. Send the displayed `run_id` and the optional reason. Keep `shownRun` fixed during refresh. Do not substitute the latest ID because this prevents a 409 for a newer run. Reload runs if Set points fails.
- On a newer or first run, show **Show the newer run** or **Show the run**. Disable Set points until display. Offer **Set up checks and agents** with `ACCESS_COMPETITION_ADMIN`.

## Competition administration

Use `views/competitionAdmin/competitionAdminView.vue` (spec 0030). See [tabs and routes](frontend-routes.md#competition-administration).

- `checks/checksAgents.vue` requires `MANAGE_SCORING_AGENTS`. Use one form for registration and edits (name, interval, concurrency, enabled state, allowed addresses and assigned competitors). Offer Make default, New key, Close and Reopen agent scoring. Show keys once in `OneTimeSecret.vue` as in `apiKeysCard.vue`.
- **Configuration** builds `config.json` in the browser from checks, target hosts, agent modes and competitor agents. Show a code block with Copy and Download. Leave SSH logins empty. Do not include the key.
- For `builtin: true` (spec 0042), show a **built-in** badge. Hide New key, Configuration and Delete. Disable the name field. Omit allowed addresses from the form. Exclude the name and allowed addresses from the payload. Show "Not used" only without assigned checks, competitors or default status.

  Below the table, use `checks/builtin/builtinAgentSetup.vue` for SSH logins, host key checks and known keys.

- `checks/builtin/builtinSecretField.vue` sends a private key or password once. After you send the value, clear the field. Do not read it back or keep it in a store, log, URL or page. Show only "set", fingerprint, time and author.
- `checks/checksSetup.vue` requires `MANAGE_SCORING_CHECKS`. Map selection to `agent_mode` and `agent_id`. For `local` checks the host is optional. Get interpreter and match help from `checks/scriptHelp.ts`. Use `v-pre` for placeholders.

## Forms and deletion

- `addCriteriaView`, `editCriteriaView` and `EditCriterias/addEditCriteria.vue` use **Manual** (`is_manual`). In `addEditCriteria.vue`, copy the criterion each time the modal opens. If you close the form without a save, keep the original. `PUT /v2/scoring/criteria/{id}` replaces each field. In `editCriteriaView`, send `is_manual`, `expected_result` and `visibility_level`. Keep loaded values for hidden fields.
- Use `components/admin/competitions/addEditCompetition.vue` for creation and the Details tab. Open competition administration after creation. With `VIEW_SCORING_CHECKS` warn that publication stops open agent scoring (`decisions/0028.*`). Public score update time is optional.
- For [organizer controls](../../docs/admin/running-a-competition.md#4-the-competition), watch `VIEW_USERS` separately from `ASSIGN_ROLES` and `VIEW_ROLES`. Ignore obsolete responses. After a save, check the selected contact and permissions again before assignment.
- Before a start or end change, call `apiClient.competitions.scoresOutside`. If scores fall outside the proposed times, ask **Save anyway** with `confirm` (spec 0027).
- Put `competitionLifecycleActions.vue` (Archive, Unarchive and Delete) under **Archive or delete** on Details (spec 0024). Recreate the form on `archived_at` changes. The competition page shows only an **Archived** badge.
- For deletion from the list or Details, require global `MANAGE_COMPETITIONS`. Request the name with `confirmCompetitionDeletion`. Send the typed `competition_name`.
- In `adminCompetitionsView.vue` show **Admin → Competitions → All competitions → Deleted** with `RESTORE_COMPETITIONS`. Watch permission changes. On access loss, close the tab and call `clear()` on `usePagedList` to discard rows and pending responses.
