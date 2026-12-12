# Troubleshooting

Audience: everyone · Describes: the module exception handlers (`*/adapter/in/web/*ExceptionHandler`), `common/web/RequestErrorHandler`, `common/security/SecurityConfig`, `app/frontend/src/App.vue` (startup check), `ScoringCompetition.isActiveAt`, `Competition.validateTimes`, `common/security/ApiKeyAuthenticationFilter`, `ApiKeyException`, `ScopeException`, `HierarchyException`, `SodException` · Checked against code: 2026-12-09

The API answers errors with `{"error": "...", "message": "..."}`, and the web app shows the `message` in an alert at the top of the page.

| You see | Status | Meaning | What to do |
| :--- | :--- | :--- | :--- |
| The app stays on "Loading backend" | — | The web app can't reach `/api/health`. | Check that the backend container runs and that its log has no startup error ([operations/maintenance.md](operations/maintenance.md)). Check that `VITE_APP_API_ENDPOINT` is `api/` ([operations/configuration.md](operations/configuration.md)). |
| `Blocked request. This host ("<name>") is not allowed.` | 403 | The dev Vite server got a `Host` it doesn't know. | Set `VITE_APP_BASE_URL` in `app/.env` to the public URL and rebuild `frontend-dev` ([operations/deployment.md](operations/deployment.md#development)). |
| `Permission denied` in the `postgresql` or `dev_backend` log (`chown`, `Cannot create resource output directory`) | — | A bind mount without an SELinux relabel flag, under rootless Podman on RHEL or Fedora. | Keep the `:z`/`:Z` flags on the mounts in `docker-compose.yaml` ([operations/deployment.md](operations/deployment.md#development)). |
| `APPLICATION FAILED TO START` … `Unsafe setting APP_REMEMBER_ME_KEY` or `ADMIN_PASSWORD` in the backend log | — | Production refuses a missing, short or example remember-me key, and a short or default first admin password. | Do what the log's `Action:` line says ([operations/configuration.md](operations/configuration.md)). For a local test, set `APP_ENVIRONMENT=dev`, never on a real server. |
| `APPLICATION FAILED TO START` … `Unsafe setting APP_ENVIRONMENT` | — | `APP_ENVIRONMENT` is something other than `production`, `dev` or `test`. | Remove it on a real server, or fix the spelling. |
| `Too many failed logins. Try again in <n> minutes.` | 429 | Too many wrong passwords for this account from this address (5), from this address (20) or for this account (30) within 15 minutes. | Wait, then log in with the right password. A backend restart also clears the counts. |
| `Authentication required` | 401 | You aren't logged in, or your session expired. | Log in again. |
| `Invalid username or password` | 401 | Login failed. It also appears for a script account whose password login is turned off. | Check the credentials. Changing `ADMIN_PASSWORD` in `.env` after the first start has no effect. The sample `competitor` and `noRolesTestUser` accounts can't log in on production servers. For script accounts, use an API key ([admin/users-roles-permissions.md](admin/users-roles-permissions.md)). |
| `A personal API key is required in the X-API-KEY header` | 401 | A score was sent without a key. A login session doesn't count. | Create a key on your profile and send it as `X-API-KEY` ([app/add_history.md](app/add_history.md#getting-an-api-key)). |
| `The API key is unknown, revoked or expired` | 401 | The key is mistyped, was revoked, expired, or belonged to a deleted user. | Check the key's state on your profile; create a new key if needed. |
| `This API key is limited to competition <id>` | 403 | The key was created for one competition only. | Use a key for this competition, or one without a limit. |
| `Missing permission RECORD_SCORING_RESULTS in competition <id>` | 403 | The key's user may not record points (any more). | Ask an admin to give the user the `scorer` or `judge` role. |
| `You need permission RECORD_SCORING_RESULTS to create API keys…` | 403 | Only users who may record points can create keys, and a judge can record only in their own competitions (never in one they compete in). | Limit the key to a competition where you judge, or ask an admin for the `scorer` role. |
| `User '<name>' can't record scores, so a key would do nothing …` | 409 | An admin tried to create a key for a user without `RECORD_SCORING_RESULTS`. | Give the user the `scorer` role first. |
| `User '<name>' already has <n> active API keys …` | 409 | The active-key limit (`API_KEY_MAX_ACTIVE_PER_USER`, 10 by default) is reached. | Revoke a key you no longer use. |
| `A key can be valid for at most <n> days …`, `The expiry date must be in the future`, `Give the key a name …` | 400 | The new key's expiry date or name isn't allowed. | Pick an earlier date (the maximum is `API_KEY_MAX_LIFETIME_DAYS`), or give the key a name. |
| `Missing required … permissions` | 403 | Your roles lack a permission key. | Ask an admin to add the key to one of your roles ([admin/users-roles-permissions.md](admin/users-roles-permissions.md)). |
| `Authentication required` | 401 | The endpoint needs a permission and no one is logged in (the session expired, or a script called it without a login). | Log in again. |
| `A role named '<name>' already exists` | 409 | Role names are unique. | Choose another name. |
| `You can't assign role '<name>': it gives permissions you don't hold yourself (…)`, or `You can't grant these permissions to role '<name>' …` | 403 | No privilege escalation: you can only give permissions you hold yourself. The message lists the ones you lack. | Ask someone who holds them ([admin/users-roles-permissions.md](admin/users-roles-permissions.md#rules-for-administrators)). |
| `You can't reset the password of '<name>': they have permissions you don't hold (…)`, also with `change` or `delete` | 403 | No takeover: changing another user's account needs every permission they hold. | Ask someone who holds them ([admin/users-roles-permissions.md](admin/users-roles-permissions.md#rules-for-administrators)). |
| `The new password must be at least 8 characters long` | 400 | Passwords set from now on need 8 characters or more. | Choose a longer password. |
| `Old password is incorrect` | 400 | Changing your own password needs the current one, also for admins. | Enter your current password, or ask another admin to reset it. |
| `Your session was ended. Log in again.` | 401 | An admin reset your password, renamed you or turned off your password login. | Log in again with the new details. |
| `You can't give yourself roles` | 403 | Nobody assigns themselves new roles. Removing your own roles is allowed. | Ask another user who can assign roles. |
| `This change would leave no user who can both assign roles and manage roles …` | 409 | No lock-out: at least one user must keep `ASSIGN_ROLES` and `MANAGE_ROLES`. | Give those permissions to another user first, then repeat the change. |
| `Role '<name>' can only be assigned globally, not in one competition` / `… can only be assigned in a competition: choose one` | 400 | The role's **Assigned** setting doesn't allow that kind of assignment. | Assign it the other way, or change the role's **Assigned** setting. |
| `Role '<name>' can only be assigned in a competition, so it can't hold permissions that work only globally: …` | 400 | A competition-only role can hold only scopable permissions. | Remove the listed permissions, or let the role be assigned globally too. |
| `Role '<name>' can't change its scope: …` | 409 | Existing assignments or permissions don't fit the new **Assigned** setting. | Remove the assignments or permissions the message names first. |
| `User '<username>' would hold <roles>, but separation-of-duties set '<set>' allows fewer than <n> of its roles per user` | 409 | A static separation-of-duties set forbids that combination (inherited roles count). | Choose different roles, or change the set. |
| `Separation-of-duties set '<set>' is already broken by <users>. Change their roles first.` | 409 | A static set can't start out broken. | Change those users' roles, or the set. |
| `You can't have <roles> active at once: separation-of-duties set '<set>' …` | 409 | A dynamic set limits the roles switched on together. | Switch one off under **Roles** in the top bar first. |
| 403 on something your role should allow, with a **Roles** button in the top bar | 403 | The role is in a dynamic separation-of-duties set and is switched off in this session. | Switch it on under **Roles**. |
| `Role '<name>' can't inherit itself` | 400 | A role was ticked under its own **Inherits**. | Untick it. |
| `Role '<a>' can't inherit '<b>': '<b>' already inherits '<a>', so this would create a cycle` | 409 | Inheritance must not loop. | Remove the other direction first, or choose another role. |
| `Role '<a>' already inherits '<b>' through another role` | 409 | The pair adds nothing: `<a>` already gets `<b>`'s permissions. | Leave it out. |
| `User '<username>' competes in '<competition>', so they can't hold a role in that competition` | 409 | Conflict of interest: competitors can't judge or organise their own competition. | Choose someone else for that competition. |
| 403 on recording points or on the **Criteria** rows of one competition, though it works in others | 403 | Your role (for example `judge`) counts only in its own competition, or you compete in this one. | Ask an admin to give you the role in this competition ([admin/users-roles-permissions.md](admin/users-roles-permissions.md#roles-in-one-competition)). |
| `Scores are not published yet`, or no per-criterion table | 403 | `publish_scores` is off for the competition. | Wait until it is published, or ask an admin ([admin/running-a-competition.md](admin/running-a-competition.md)). |
| The score chart stops updating | — | The competition's `score_showtime` has passed. This is intended. | Admins still see updates. |
| `Start and end time are required` | 400 | A competition was saved without a start or end time. | Fill in both. |
| `The end time must be after the start time` | 400 | A competition's end time is at or before its start. | Fix the times ([admin/running-a-competition.md](admin/running-a-competition.md)). |
| `The score show time must be between the start and the end time` | 400 | The public score update time is before the start or after the end, so the public chart would be empty or show the final standings live. | Set it within the competition, usually a little before the end. |
| `Competition is not active` | 400 | Scores were sent before the start time or after the end time. | Check the competition's times. Scores can't be recorded outside them. |
| `Points given have to be between 0 and …` | 400 | The points exceed the criterion's total. | Send a value within the range. |
| `This email belongs to user '…'. Link the competitor to that user, or use another email.` | 409 | The competitor's email is a user's, so they are probably the same person. | Confirm the link in the form (needs `ASSIGN_ROLES`), or use the competitor's own email. |
| `You can't link a competitor to user '…': you need ASSIGN_ROLES` | 403 | Linking a competitor to a user takes rights away from that user. | Ask someone with `ASSIGN_ROLES`. |
| `No user has the email '…'` | 400 | A link was asked for, but no user has that email. | Check the email. |
| `Scoring criterion … is not part of competition …` | 404 | The criterion isn't linked to that competition. | Check the criterion ID, or link it on the competition's **Edit Criteria** page. |
| `Points given can't be negative` | 400 | A negative score was sent. | Send 0 or more. |
| `Scoring criterion '…' can't have total points …: a competitor in '…' already has …` | 409 | Lowering the total would leave a recorded score above it. | Keep the total, or record a lower score for that competitor first. |
| `Competitor … is not assigned to competition …` | 404 | The competitor isn't in that competition. | Add them on the competition's **Edit Competitors** page. |
| `… not found with id: …` | 404 | The ID doesn't exist. | Check the ID ([app/add_history.md](app/add_history.md#finding-the-ids)). |
| `… cannot be deleted …`, `… is used by …`, `… is assigned to …` | 409 | Something still depends on what you are deleting. | See [admin/deleting-things.md](admin/deleting-things.md). |
| `A record with … already exists` | 409 | A name or key that must be unique is already taken. | Use another name. |
| `The request body is not valid JSON`, `Field '<name>' has an invalid value` | 400 | A script sent broken JSON, or a value of the wrong type (text where a number belongs). | Fix the request body ([app/add_history.md](app/add_history.md)). |
| `Invalid value for '<name>'`, `Required parameter '<name>' is missing`, `Can't sort by '<name>'` | 400 | A wrong or missing value in the address: a non-number id, a missing query parameter, or a `sort` on a field the list doesn't have. | Fix the URL. |
| `<field>: <reason>`, such as `points: must not be null` or `email: must not be blank` | 400 | A required field is missing or breaks a rule. Several are joined with `;`. | Fill in the field. A username may contain only the letters A-Z and a-z, digits, `.`, `_` and `-`. |
| `An unexpected error occurred` | 500 | An error the app doesn't handle. | The backend log has the cause. Report it with the time it happened. |
