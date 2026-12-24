# Troubleshooting

Audience: everyone · Describes: the module exception handlers (`*/adapter/in/web/*ExceptionHandler`), `common/web/RequestErrorHandler`, `common/security/SecurityConfig`, `app/frontend/src/App.vue` (startup check), `services/http.ts` (401), `composables/useAuthRehydrate.ts`, `ScoringCompetition.isActiveAt`, `Competition.validateTimes`, `common/security/ApiKeyAuthenticationFilter`, `ApiKeyException`, `ScopeException`, `HierarchyException`, `SodException`, `AgentRequests`, `ScoringCompetition.assertScoresCanChange`, the scoring agent (`app/agent`), the Server Built-in Agent (`BuiltinAgentService`, `BuiltinAgentFilesAdapter`) · Checked against code: 2026-12-24

The API returns `{"error": "...", "message": "..."}`. The app shows `message` at the top of the page.

## Startup and deployment

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| The app stays on "Loading backend" | — | Cannot reach `/api/health`. | Examine the backend container and [startup log](operations/maintenance.md). Make sure that [`VITE_APP_API_ENDPOINT`](operations/configuration.md) is `api/`. |
| `Blocked request. This host ("<name>") is not allowed.` | 403 | Vite does not recognize the `Host` header. | Set `VITE_APP_BASE_URL` in `app/.env` to the public URL. Rebuild [`frontend-dev`](operations/deployment.md#development). |
| `Permission denied` in the `postgresql` or `dev_backend` log (`chown`, `Cannot create resource output directory`) | — | Missing SELinux relabel flag on a bind mount (rootless Podman, RHEL or Fedora). | Keep `:z`/`:Z` on mounts in [`docker-compose.yaml`](operations/deployment.md#development). |
| `APPLICATION FAILED TO START` … `Unsafe setting APP_REMEMBER_ME_KEY` or `ADMIN_PASSWORD` in the backend log | — | Production rejects a missing, short or example remember-me key or a short or default initial admin password. | Follow the [configuration](operations/configuration.md) instructions in the log (`Action:`). Use `APP_ENVIRONMENT=dev` only for local tests. |
| `APPLICATION FAILED TO START` … `Unsafe setting APP_ENVIRONMENT` | — | Allowed values for `APP_ENVIRONMENT` are `production`, `dev` and `test`. | Correct the value or remove the setting in production. |
| `An unexpected error occurred` | 500 | Unhandled error. | Examine the backend log for the cause. Report the error and time. |

## Login and accounts

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `Too many failed logins. Try again in <n> minutes.` | 429 | Too many incorrect passwords in 15 minutes. Limits are 5 for each account and address pair, 20 for each address or 30 for each account. | Wait for the specified time. Log in with the correct password. A backend restart clears the counts. |
| `Authentication required` | 401 | A protected request has no login. The session expired or a script omitted authentication. | Log in again. |
| `Invalid username or password` | 401 | Incorrect credentials or disabled password login. | Examine the credentials. After initial startup, a change to `ADMIN_PASSWORD` in `.env` has no effect. Production excludes sample logins (`competitor` and `noRolesTestUser`). Use an [API key for scripts](admin/users-roles-permissions.md#signups-and-users). |
| `User with username already exists: <name>` | 409 | An account or pending signup reserves this username during signup, creation, approval and renaming. | Select another name or approve or decline the pending signup first. |
| `User '<username>' is the account of scoring agent '<name>' in competition '<competition>'. …` | 409 | **Users** blocks agent account deletion and renaming. | Delete or rename the agent under **Agents** on the competition admin page. |
| `You can't reset the password of '<name>': they have permissions you don't hold (…)`, also with `change` or `delete` | 403 | Changes to another account require `MANAGE_USERS` and all the user's global permissions. | Ask an [administrator](admin/users-roles-permissions.md#rules-for-administrators) who holds them. |
| `The new password must be at least 8 characters long` | 400 | Signup, account creation, changes and resets require at least 8 characters. | Select a longer password. |
| `Old password is incorrect` | 400 | You must supply your current password, also as an admin. | Enter your current password or ask another admin for a reset. |
| `Your session was ended. Log in again.` | 401 | An admin reset your password, renamed your account or disabled password login. | Log in again with valid credentials. The app returns to your previous page. |
| `Couldn't load your permissions, so most actions are hidden. …` | — | Login succeeded but `GET /v2/user/me/session` failed. The app hides actions that require permissions. | Reload the page. If the problem continues, check the backend log. |
| `Your email is the email of competitor '<name>' in '<competition>'. …` | 409 | An unlinked competitor shares your email. This conflict of interest blocks your email change. You can change other fields. | Ask an authorized admin to link you (`MANAGE_COMPETITORS` and `ASSIGN_ROLES`) or change your email (`MANAGE_USERS`). |

## API keys

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `A personal API key is required in the X-API-KEY header` | 401 | Missing personal key. A login session is insufficient. | [Create a key](app/add_history.md#getting-an-api-key) on your profile. Send it as `X-API-KEY`. |
| `The API key is unknown, revoked or expired` | 401 | Invalid key, deleted user or personal key on a registered agent account. | Check key status on your profile. If necessary, create a new key. |
| `A scoring agent account can use only agent keys.` | 409 | Attempt to enable login, reset a password or create a personal key for an agent. | Use **Agents** to manage the account. For direct scoring, use a separate user with scoring permission. |
| `This API key is limited to competition <id>` | 403 | The key applies to another competition. | Use a key for this competition or an unrestricted key. |
| `Missing permission RECORD_SCORING_RESULTS in competition <id>` | 403 | The key owner lacks scoring permission. | Ask an admin for `scorer` or `judge`. |
| `You need permission RECORD_SCORING_RESULTS to create API keys…` | 403 | Personal key creation requires scoring permission. Judges can score only where they judge. They cannot score where they compete. | Limit the key to your competition or ask an admin for `scorer`. |
| `User '<name>' can't record scores, so a key would do nothing …` | 409 | An admin requested a key for a user without `RECORD_SCORING_RESULTS`. | Give the user `scorer` first. |
| `User '<name>' already has <n> active API keys …` | 409 | Creation or renewal exceeds [`API_KEY_MAX_ACTIVE_PER_USER`](operations/configuration.md#api-key-limits) (default 10). | Revoke an unused key. |
| `A key can be valid for at most <n> days …`, `The expiry date must be in the future`, `Give the key a name …` | 400 | Invalid key name or expiration date. | Supply a name or select a future date within `API_KEY_MAX_LIFETIME_DAYS`. |
| `You can't revoke a key of '<user>': it gives permissions you don't hold yourself (…)` | 403 | To revoke another user's key, you must have `MANAGE_API_KEYS` and all their permissions in the key's scope. | Ask the owner or an authorized administrator to revoke the key. |
| `This path takes a personal API key, not an agent key` (or the reverse) | 401 | Agent key on the personal score endpoint or personal key on the agent API. | Use the [correct key type](app/scoring-agents.md#agent-keys). |

## Roles and permissions

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `Missing required … permissions` | 403 | Missing permission key. | Ask an admin to add the [permission](admin/users-roles-permissions.md#permission-keys) to a role you hold. |
| `A role named '<name>' already exists` | 409 | Duplicate role name. | Select another name. |
| `You can't assign role '<name>': it gives permissions you don't hold yourself (…)`, or `You can't grant these permissions to role '<name>' …` | 403 | You lack the listed permissions. | Ask an [administrator](admin/users-roles-permissions.md#rules-for-administrators) who holds them. |
| `You can't give yourself roles` | 403 | You can remove your own roles but cannot assign new ones to yourself. | Ask another user with assignment permission. |
| `You can't remove role '<name>' from '<user>': it gives permissions you don't hold yourself (…)` | 403 | To add or remove another user's assignment, you must have all permissions it grants in that scope. The request changed nothing. | Keep the assignment or ask an [administrator](admin/users-roles-permissions.md#rules-for-administrators) with those permissions. |
| `This change would leave no user who can both assign roles and manage roles …` | 409 | At least one user with password login must keep `ASSIGN_ROLES` and `MANAGE_ROLES`. | Give the two permissions to another user. Retry the change. |
| `Role '<name>' can only be assigned globally, not in one competition` / `… can only be assigned in a competition: choose one` | 400 | The role's **Assigned** setting excludes this scope. | Select the other scope or change **Assigned**. |
| `Role '<name>' can only be assigned in a competition, so it can't hold permissions that work only globally: …` | 400 | Only scopable permissions can apply to a competition-only role. | Remove the listed permissions or permit global assignment. |
| `Role '<name>' can't change its scope: …` | 409 | Assignments or permissions conflict with **Assigned**. | Remove the listed assignments or permissions first. |
| `Role '<name>' can't inherit itself` | 400 | The role appears under its own **Inherits**. | Clear the selection. |
| `Role '<a>' can't inherit '<b>': '<b>' already inherits '<a>', so this would create a cycle` | 409 | The proposed link causes an inheritance cycle. | Remove the reverse link or select another role. |
| `Role '<a>' already inherits '<b>' through another role` | 409 | `<a>` inherits the permissions of `<b>` indirectly. | Omit this link. |

## Separation of duties

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `User '<username>' would hold <roles>, but separation-of-duties set '<set>' allows fewer than <n> of its roles per user` | 409 | A static set excludes this combination. Inherited roles count. | Select other roles or change the set. |
| `Separation-of-duties set '<set>' is already broken by <users>. Change their roles first.` | 409 | Current assignments conflict with the proposed static set. | Change the users' roles or the set. |
| `You can't have <roles> active at once: separation-of-duties set '<set>' …` | 409 | A dynamic set limits simultaneous roles. | Switch off a role under **Roles** in the top bar. |
| `User '<name>' would automatically activate …` | 409 | Inherited roles exceed a [dynamic limit](admin/users-roles-permissions.md#separation-of-duties) with all switches off. | Remove an assignment or inheritance link. Retry the change. |
| Unexpected 403 with **Roles** in the top bar | 403 | A dynamic set role is off in this session. | Switch it on under **Roles**. |
| `A dynamic set can't hold both …` | 400 | One role inherits the other directly or indirectly. | Remove the inheritance link or change the set. |

## Competition times and results

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `User '<username>' competes in '<competition>', so they can't hold a role in that competition` | 409 | Competitors cannot judge or organize their competition. | Select another person. |
| `The competition was saved, but the organiser role wasn't given.` | Varies | The competition and role assignment use separate requests. | Examine the warning. Check the [contact and your permissions](admin/running-a-competition.md#4-the-competition). Select **Make this person the organiser** on the saved competition. Select **Save**. |
| 403 for scoring or **Criteria** in only one competition | 403 | Your role (such as `judge`) applies elsewhere or you compete here. | If eligible, ask an admin for the [competition role](admin/users-roles-permissions.md#roles-in-one-competition). |
| `Scores are not published yet`, or no table of criterion results | 403 | `publish_scores` is off. | Wait for publication or ask an [admin](admin/running-a-competition.md#6-what-people-see-and-when). |
| The score chart stops updating | — | The competition reached `score_showtime`. | No action necessary. Admins continue to see updates. |
| `Start and end time are required` | 400 | Missing start or end time. | Enter the start and end times. |
| `The end time must be after the start time` | 400 | The end is at or before the start. | Correct the [competition times](admin/running-a-competition.md#4-the-competition). |
| `The score show time must be between the start and the end time` | 400 | Outside this range, the public chart can stay empty or show live final results. | Select a time in the competition period or leave it empty for updates through the end. |
| `Competition is not active` | 400 | A personal score arrived before the start or after the end. | Examine the competition times. Send personal scores only during this period. |
| `Points given have to be between 0 and …` | 400 | Points below 0 or above the criterion maximum. | Send a score in the permitted range. |
| `Scoring criterion … is not part of competition …` | 404 | Missing criterion link. | Examine the criterion ID or link it under **Criteria** on the competition admin page. |
| `Points given can't be negative` | 400 | Negative points without a maximum. | Send 0 or more. |
| `Scoring criterion '…' can't have total points …: a competitor in '…' already has …` | 409 | A recorded score exceeds the proposed maximum. | Check earlier and deleted scores. Keep the maximum high enough for each score that can count. |
| `Competitor … is not assigned to competition …` | 404 | Scoring or criterion results require membership. | Add the competitor under **Competitors** on the competition admin page. |

## Competitor links

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `Competitor '…' is linked to user '…'. Change the user's profile instead.` | 409 | The user's profile supplies the name, email and school. | Edit the profile or unlink the competitor first. |
| `Competitor '…' is already linked to user '…'. Unlink it first.` | 409 | The competitor has a link to a different user. | Unlink the competitor. Link the correct user. |
| `Competitor '…' isn't linked to a user.` | 409 | The competitor has no link to remove. | No action necessary. |
| `User '…' is the account of scoring agent '…' in '…': a competitor can't be linked to an agent` | 403 | With this link, the agent cannot score. | Link the competitor to their personal account. |
| `You can't link a competitor to user '…': you need ASSIGN_ROLES` | 403 | The link prevents [access to scoring in that competition](admin/users-roles-permissions.md#conflict-of-interest). | Ask an authorized user with `ASSIGN_ROLES`. |
| `User not found with id: …` | 404 | The selected user does not exist. | Select the user again. |

## Request errors

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `… not found with id: …` | 404 | Unknown ID. | [Check the ID](app/add_history.md#finding-the-ids). |
| `… cannot be deleted …`, `… is used by …`, `… is assigned to …` | 409 | Other records depend on this item. | See [deletion rules](admin/deleting-things.md#what-is-refused-and-what-to-do). |
| `A record with … already exists` | 409 | Duplicate name or key. | Use a different name or key. |
| `The request body is not valid JSON`, `Field '<name>' has an invalid value` | 400 | Invalid JSON or type, such as text for a number. | Correct the [request body](app/add_history.md). |
| `Invalid value for '<name>'`, `Required parameter '<name>' is missing`, `Can't sort by '<name>'` | 400 | Invalid ID, missing query parameter or unknown `sort` field. | Correct the URL. |
| `status: must be one of all, upcoming, ongoing, finished` | 400 | Unknown `status` in a competition list request. | Use a listed value in any case or omit `status`. |
| `A required field is missing` | 400 | Missing value on a user, role or permission endpoint. | Send all required fields in Swagger. |
| `<field>: <reason>`, such as `points: must not be null` or `email: must not be blank` | 400 | Missing or invalid field. The separator between errors is `;`. | Correct the field. Usernames permit only A-Z, a-z, digits, `.`, `_` and `-`. |

## Score history and competition deletion

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `Scores of competition '<name>' are published. Turn off Publish Scores before changing scores.` | 409 | Publication blocks **Add score**, `POST /v2/scoring/history`, corrections, deletions, **Set points** and **Release**, even before the end. | If necessary, turn off **Publish Scores** first. |
| `Competition '<name>' is archived. Unarchive it before changing it.`, `Competition is archived` | 409 | Archived competitions are read-only and refuse API keys. | Ask an admin to unarchive the competition. |
| `The competition hasn't ended yet`, `Publish the scores before archiving` | 409 | Archiving requires an ended competition with published scores. | Wait until the competition ends. Publish the scores before you select **Archive**. |
| `Competition '<name>' has recorded scores. Archive it first.` | 409 | A competition with scores requires an archive before deletion. | Archive the competition. Follow the [deletion procedure](admin/deleting-things.md#deleting-scores-and-competitions). |
| `A deleted competition is called '<name>'. Restore it or wait until <date>.` | 409 | Deleted competitions retain their names until the purge. | Select another name or restore the competition under **Admin → Competitions → All competitions → Deleted**. |
| `This score was corrected meanwhile. Reload and try again.` | 409 | Another correction finished first. | Reload the score history. Correct the current row. |
| `Type the current competition name to confirm deletion.` | 409 | Missing or incorrect name. | Reload the competition. Enter its exact name. |
| `This change would make a score exceed the maximum for its criterion.` | 409 | Deletion or restoration can expose an earlier score above the maximum. | Examine the history and criterion maximum. |
| `The filter now matches <n> scores, not <m>. Reload the summary and try again.` | 409 | Scores changed after the deletion summary. | Reload the summary. Confirm the new selection. |

## Checks and scoring agents

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `Scoring agent '<name>' is disabled`, `… doesn't accept calls from <address>`, `This key belongs to no scoring agent of its competition` | 403 | Disabled agent, source outside permitted ranges (check the proxy address) or key without a matching agent. | Under **Agents**, enable the agent, change addresses with **Edit** or register the agent again. |
| Agent log shows `Arbitaja refuses this agent; no rounds until it accepts the key again` | 401/403 | Revoked or expired key, disabled agent or missing `scorer` role. | Check **Agents** on the competition admin page. If necessary, issue a **New key**. |
| A check reports `error` with `isn't in known_hosts` or `doesn't match known_hosts` | — | `strict` rejects hosts missing from `known_hosts`. All modes except `off` reject changed keys. A rebuild or impersonation can cause this. | Before you add a key or remove an obsolete line, make sure that the host identity is correct. Use [`jump/target` names](operations/scoring-agent.md#host-keys-and-jump-hosts) for overlapping networks. |
| A check reports `error` with `handshake failed` / `unable to authenticate`, or `no user for target host …` / `no identity_files or password_file for …` | — | Missing or incorrect SSH login for the target or jump host. | Correct `ssh.default` or `ssh.hosts.<name>` in the agent configuration. |
| A check reports `error` with `the agent runs as root: set local_user` | — | `local` checks cannot run as root. | Set `local_user` or run the agent as an unprivileged user, as in the standalone Docker image. |
| `target_host_id: is required for ssh checks` | 400 | `ssh` requires a target. Only `local` permits an empty target. | Select a target host or use `local`. |
| Rejected outcome `Check <id> runs on another agent for competitor <id>` | — | The named agent, competition default or competitor assignment sends this check elsewhere. | Examine the agent in **Checks setup** and competitor selections under **Agents**. The previous agent drops the check at its next poll. |
| **Checks setup** shows `No default agent.` | — | One or more competitors have no agent for this check. | Select an agent for the check or use **Make default** under **Agents**. For competitor routing, you can assign one agent to each competitor. |
| **Checks setup** shows `Can't fill: …` and skips a competitor | — | A host or expected output uses a missing variable. | Supply it under **Competitor variables**. |
| `Agent scoring of competition '<name>' is closed. Reopen it before changing checked scores.` | 409 | **Set points** and **Release** require open agent scoring. | Reopen scoring under **Agents** or record the score in **Score history** when permitted. |
| `agent_id: is required when agent_mode is agent`, `agent_id: only with agent_mode agent` | 400 | Agent and mode are incompatible. | Select a named agent only in [`agent` mode](app/scoring-agents.md). |
| `Scoring agent '<name>' is the competition's default agent. Make another agent the default first.` | 409 | Another standalone agent prevents default agent deletion. | Select **Make default** on another agent. Delete the previous agent. |
| `Scoring criterion '<name>' is tested by a scoring check, so it can't be manual. Delete the check first.` | 409 | Manual criteria cannot have checks. | Delete the check in **Checks setup** or leave the criterion automatic. |
| `Agent scoring of competition '<name>' can be closed at its end time or later.` | 409 | Agent scoring cannot close early. | Wait until the end time. |
| `expected_output: not a valid RE2 pattern (…)` | 400 | RE2 and the agent do not support lookarounds or backreferences. | Remove these from the expression. |
| `The scores are published: the run is stored but records no score` (agent log, `-debug`) | — | Publication stops agent scoring. | To resume, turn off **Publish Scores**. Closed scoring stays closed. |
| Agent logs show `dropping outcome rejected as too large` | 413 | A proxy rejected one outcome. The agent skipped that run. | Permit 5 MiB at each proxy on the [agent outcomes path](operations/deployment.md#routing). Examine the next run. |

## Server Built-in Agent

| Message or symptom | HTTP | Cause | Action |
| :--- | :--- | :--- | :--- |
| `APPLICATION FAILED TO START` … `Unsafe setting BUILTIN_AGENT_DIR: the backend can't write to …` | — | With `BUILTIN_AGENT_ENABLED=true`, the backend user must have write access to the agent's `keys/` and `config/` directories. | Use the [Compose volumes](operations/deployment.md#server-built-in-agent) or set `BUILTIN_AGENT_ENABLED=false`. |
| `The Server Built-in Agent isn't turned on on this server.` | 404 | With `BUILTIN_AGENT_ENABLED` off, the app hides **Admin → System → Built-in agent** and **SSH logins**. | [Enable the agent](operations/scoring-agent.md#server-built-in-agent). |
| `Competition <id> has no Server Built-in Agent.` | 404 | Archived or deleted competition, or pending setup after activation (up to 5 minutes). | Unarchive the competition or wait a few minutes. |
| `The Server Built-in Agent can't be renamed`, `… manages its key itself`, `… has no allowed addresses …`, `… can't be deleted: disable it instead` | 409 | The server manages this agent. | Disable it to stop it in this competition. |
| `'builtin' is reserved for the Server Built-in Agent. Choose another name.` | 409 | The server uses `agent-<competition id>-builtin`. | Select a different agent name. |
| `private_key: the key has a passphrase …`, `private_key: … keys aren't supported …`, `private_key: not a private key file …` | 400 | The built-in agent requires an unencrypted OpenSSH or PEM key (Ed25519, ECDSA or RSA), maximum 16 KB. | For a protected key, remove the passphrase from a copy (`ssh-keygen -p -N "" -f <copy>`). Paste the copy. |
| `This key is already listed for <host>` | 409 | Duplicate host key. | No action necessary. |
| **Built-in agent** shows no poll or `never` | — | The `agent` service did not start (missing `--profile agent`) or cannot reach nginx. | Run `docker compose --profile prod --profile agent up -d`. Check `docker logs agent`. |
| A built-in agent check reports `error` with `no user for target host …` | — | No usable host or competition login. Only approved competitions can use server defaults. | Check **The agent uses** for missing values. Supply them under **Agents → SSH logins**. |
