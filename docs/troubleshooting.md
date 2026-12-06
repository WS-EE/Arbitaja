# Troubleshooting

Audience: everyone · Describes: the module exception handlers (`*/adapter/in/web/*ExceptionHandler`), `common/security/SecurityConfig`, `app/frontend/src/App.vue` (startup check), `ScoringCompetition.isActiveAt` · Checked against code: 2026-12-06

The API answers errors with `{"error": "...", "message": "..."}`, and the web app shows the `message` in an alert at the top of the page.

| You see | Status | Meaning | What to do |
| :--- | :--- | :--- | :--- |
| The app stays on "Loading backend" | — | The web app can't reach `/api/health`. | Check that the backend container runs and that its log has no startup error ([operations/maintenance.md](operations/maintenance.md)). Check that `VITE_APP_API_ENDPOINT` is `api/` ([operations/configuration.md](operations/configuration.md)). |
| `Authentication required` | 401 | You aren't logged in, or your session expired. For score scripts, the API key is wrong or missing. | Log in again. For scripts, check `X-API-KEY`. |
| `Invalid username or password` | 401 | Login failed. | Check the credentials. Changing `ADMIN_PASSWORD` in `.env` after the first start has no effect. |
| `Missing required … permissions` | 403 | Your roles lack a permission key. | Ask an admin to add the key to one of your roles ([admin/users-roles-permissions.md](admin/users-roles-permissions.md)). |
| `Authentication is required` | 403 | A scoring page or request that needs a login was made without one. | Log in. |
| `Scores are not published yet`, or no per-criterion table | 403 | `publish_scores` is off for the competition. | Wait until it is published, or ask an admin ([admin/running-a-competition.md](admin/running-a-competition.md)). |
| The score chart stops updating | — | The competition's `score_showtime` has passed. This is intended. | Admins still see updates. |
| `Competition is not active` | 400 | Scores were sent before the start time or after the end time. | Check the competition's times. Scores can't be recorded outside them. |
| `Points given have to be between 0 and …` | 400 | The points exceed the criterion's total. | Send a value within the range. |
| `Competitor … is not assigned to competition …` | 404 | The competitor isn't in that competition. | Add them on the competition's **Edit Competitors** page. |
| `… not found with id: …` | 404 | The ID doesn't exist. | Check the ID ([app/add_history.md](app/add_history.md#finding-the-ids)). |
| `… cannot be deleted …`, `… is used by …`, `… is assigned to …` | 409 | Something still depends on what you are deleting. | See [admin/deleting-things.md](admin/deleting-things.md). |
| `A record with … already exists` | 409 | A name or key that must be unique is already taken. | Use another name. |
| `An unexpected error occurred` | 500 | An error the app doesn't handle. Two known causes: a request with a missing field, and a change made without logging in (`.ai/specs/0002.*`). | The backend log has the cause. Report it with the time it happened. |
