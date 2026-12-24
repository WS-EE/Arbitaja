# Release notes

Audience: operators, automation authors, admins · Describes: changes between releases (git tags `v*`) · Checked against code: 2026-12-24

What changes for people and scripts in each release. **Breaking** marks a change that can make an outside script, an agent or a habit stop working. Each item links the page with the details. When a release is published, its section here becomes the GitHub release's description.

## Unreleased

Changes on `devel` since `v2.1.1-alpha`.

### Breaking

- **Inherited roles.** The server refuses an assignment, inheritance link or set change that activates conflicting roles automatically. Existing sessions lose access through the conflicting junior roles until the administrator [corrects the conflict](admin/users-roles-permissions.md#separation-of-duties).
- **Registered scoring agents.** The upgrade disables password login on these accounts. Personal keys on them stop working. Use [agent keys](app/scoring-agents.md#agent-keys) for agent reports. Use a separate account for direct scores.
- **Deletion requires confirmation.** For a competition with scores, send the exact `competition_name` in the query. For bulk score deletion, send both `competition_name` and `expected_count`. See [Deletion requests](admin/deleting-things.md#deleting-scores-and-competitions).
- **Criterion maximum.** The server rejects a maximum below an earlier score or a deleted score that can count again. See [Competition administration](admin/running-a-competition.md).
- **Passwords and keys.** Signup and direct account creation require at least 8 characters for a password. The active key limit also applies to renewal. See [Accounts and permissions](admin/users-roles-permissions.md) and [API keys](security.md).
- **Script output.** For output above 1 MiB, `exact`, `regex` and `wildcard` report an error. The score stays the same. The `contains` rule examines the full output. See [Scoring agent](operations/scoring-agent.md).

- **No scores while the scores are published.** `POST /api/v2/scoring/history` and **Add score** now answer `409 Scores of competition '<name>' are published. Turn off Publish Scores before changing scores.` while the competition's **Publish Scores** is on, also before its end time. Before, they recorded the score (`201`). A script that records into a competition whose scores were published early now gets `409`; turn Publish Scores off to record again. Agent outcomes, corrections and deletes were already refused then. See [app/add_history.md](app/add_history.md#responses) and [decision 0041](../.ai/decisions/0041.accepted.published-scores-refuse-every-new-score.md).
- **Removing roles from another user needs what the roles give.** `PUT /v2/user/{id}/roles` that removes an assignment from someone else answers `403` unless you hold every permission that assignment gives, the same check as adding it; the whole request then changes nothing. Removing your own roles is unchanged. See [admin/users-roles-permissions.md](admin/users-roles-permissions.md#rules-for-administrators) and [decision 0040](../.ai/decisions/0040.accepted.no-takeover-of-stronger-accounts-roles-and-keys.md).
- **Revoking another user's API key needs what they hold.** `DELETE /v2/user/{userId}/api-keys/{id}` for someone else needs `MANAGE_API_KEYS` and every permission the owner holds in the key's scope, as creating it does (`403` otherwise). Revoking your own key is unchanged. See [security.md](security.md) and [decision 0040](../.ai/decisions/0040.accepted.no-takeover-of-stronger-accounts-roles-and-keys.md).
- **Your own email can't make you a competitor.** Changing your own email is refused (`409`) while it is the email of an unlinked competitor in a competition that isn't deleted; ask someone who manages competitors to link you, or someone who manages users to change it. See [admin/users-roles-permissions.md](admin/users-roles-permissions.md#signups-and-users) and [decision 0039](../.ai/decisions/0039.accepted.own-email-cant-lift-the-conflict-of-interest.md).

### Changes

- The [competition form](admin/running-a-competition.md) updates the contact list when permissions change. Selecting another contact or using **Discard** cancels a pending role assignment. A warning identifies a failed role assignment after a successful save.
- [Scoring agents](operations/scoring-agent.md#what-it-does) send smaller batches after HTTP 413. Both proxies accept up to 5 MiB on the agent outcomes path.
- The development proxy and Swagger UI use the [configured OpenAPI path](operations/configuration.md). The production proxy blocks that path under `/api`.
- [Remember me](security.md) can start a new session if the browser loses its session cookie within 150 seconds of login.
- Switching roles clears previously loaded score history and check output when access changes. Losing access to [Competition admin](admin/running-a-competition.md) closes the page.
- Archiving a competition now protects it from simultaneous edits and criterion changes. Unarchiving cannot undo a [deletion](admin/deleting-things.md).
- The [role menu](admin/users-roles-permissions.md#separation-of-duties) updates in all tabs after a successful change. A refused change keeps the confirmed selection. If you lose restore access, the **Deleted** tab closes and clears its data.
- A zero byte in [script output](app/scoring-agents.md) no longer prevents the server from saving a batch of results. The server replaces each zero byte with U+FFFD.
- [Competition admin](admin/running-a-competition.md) updates the list after a role change and loads all pages. **Checks setup** warns when a check needs a default agent and none is set.
- The [chart legend](judge/recording-points.md) controls each line separately, including lines for competitors with the same display name.
- The [agent container](operations/scoring-agent.md#how-it-runs) now collects terminated child processes after timeouts. Recreate existing containers. For standalone Docker installations, use `--init`.
- You can save the competition without a **Public Score Update Time**. The form also explains the limits of the organiser role. See [Competition details](admin/running-a-competition.md).
- [Score changes](admin/running-a-competition.md) that wait for another request cannot alter published results. Pending agent reports cannot change points after scoring closes.
- [Sessions](security.md) keep their browser ID during API key requests. A change to role assignments can switch off conflicting selections.
- The [scoring agent](operations/scoring-agent.md) discards obsolete queued checks. The server checks the current assignment before it stores a pending report.
- Upgrade the [built-in agent and backend](operations/scoring-agent.md#how-it-runs) together. The agent keeps learned host keys across configuration changes. A request to forget another host cannot repeat an earlier removal.
- [PowerShell on Linux](operations/scoring-agent.md#powershell-on-linux) keeps empty environment variables in SSH checks, including on PowerShell 7.4.2.
- The competition page hides **Add score** during publication. The dashboard and the criterion details use the same saved name. Each new hold has one audit event. See [Scores](judge/recording-points.md).
- The server rejects new criterion links for archived competitions. The server hides the roster of a deleted competition. See [Competition administration](admin/running-a-competition.md).
- API keys authenticate a single request without a browser session. The server checks dynamic role conflicts in both configuration sequences. A user can keep the current school without permission to list schools. See [Access control](admin/users-roles-permissions.md).
- The agent stops queued scripts after notice of closure. It keeps backslashes in quoted paths and accepts comments in `known_hosts`. See [Scoring agent](operations/scoring-agent.md).
- The initial administrator account stays active if its name matches a sample account. The server can restart after a change to `ADMIN_USERNAME`. The proxy and health checks use the configured port and base path. See [Configuration](operations/configuration.md).

- **Server Built-in Agent** (off by default): with `BUILTIN_AGENT_ENABLED=true` and `--profile agent`, the Compose stack runs a scoring agent next to Arbitaja that every competition has, set up in the browser: SSH logins and host keys on the competition's **Agents** tab, server settings under **Admin → System → Built-in agent** (new key `MANAGE_BUILTIN_AGENT`, admin only). It never becomes a competition's default agent by itself. `builtin` is now a reserved agent name: an existing agent named `builtin` is renamed `builtin-<agent id>`, and its account `agent-<competition id>-builtin-<agent id>`. Its key keeps working; only something that looks the agent or account up by name has to change. A competitor can't be linked to a scoring agent's account any more (`403`). Its SSH keys and passwords are kept on the `agent-config` volume, not in the database: back that volume up too. See [operations/scoring-agent.md](operations/scoring-agent.md#server-built-in-agent), [security.md](security.md) and [decision 0037](../.ai/decisions/0037.accepted.server-built-in-agent-holds-credentials-from-the-browser.md).
- The admin menu is grouped by what the pages hold: **Competitions** (All competitions, Criteria), **People** (Users, Signup approvals, Schools), **Access** (Roles, Separation of duties, API keys) and **System** (Built-in agent, Audit log). The pages and their addresses are unchanged.
- The scoring agent has a `-keys-dir` mode that serves several competitions, one key file each (used by the built-in agent).
- Every email change, your own or someone else's, is audited as **Email changed** (`USER_EMAIL_CHANGED`) with the old and the new email.
- The web app sends you to the login page and back when your session ends, instead of failing on the page.
- Saves that replace a whole set (role assignments, role permissions, inherited roles, details) wait until that set has loaded, so they can't save an empty list by accident.
- Checks tab: the opened run stays on screen while the tab refreshes, and **Set points** waits until you have seen a newer run.
- **Delete all matching** deletes exactly the scores its summary counted.
- Deleting a competition without scores no longer fails with a generic `409` when a judge's score on a checked criterion was deleted and purged: its hold goes with the competition. See [admin/deleting-things.md](admin/deleting-things.md).
- One deleted competition the purge can't remove no longer stops the whole purge: the others are purged, and it stays deleted and restorable. Each purged competition now has its own **Deleted data purged** entry in the audit log. See [operations/maintenance.md](operations/maintenance.md#the-purge-of-deleted-data).
- An agent's outcome no longer overwrites a judge's score on a checked criterion saved at the same moment: it waits for that score and answers `held`.
