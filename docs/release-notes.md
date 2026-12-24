# Release notes

Audience: operators, automation authors, admins · Describes: changes between releases (git tags `v*`) · Checked against code: 2026-12-24

**Breaking** marks changes that can stop scripts, agents or usual procedures. Follow the links for details. Each release section becomes the GitHub release description.

## Unreleased

Changes on `devel` since `v2.1.1-alpha`.

### Breaking

- **Inherited roles.** The server rejects assignments, inheritance links or set changes that automatically enable conflicting roles. Existing sessions lose access through conflicting junior roles until an administrator [removes the conflict](admin/users-roles-permissions.md#separation-of-duties).
- **Registered agents.** The upgrade disables password login and personal keys on agent accounts. Use [agent keys](app/scoring-agents.md#agent-keys) for reports. Use a different account for direct scores.
- **[Deletion](admin/deleting-things.md#deleting-scores-and-competitions).** For competitions with scores, send the exact `competition_name` in the query. For bulk score deletion, send `competition_name` and `expected_count`.
- **[Criterion maximum](admin/running-a-competition.md#3-scoring-criteria).** The server rejects a maximum below an earlier or deleted score that can count again.
- **[Accounts](admin/users-roles-permissions.md) and [keys](security.md#the-api-keys).** Passwords must have 8 characters or more for signup and direct account creation. The active key limit includes renewals.
- **[Script output](operations/scoring-agent.md).** Above 1 MiB, `exact`, `regex` and `wildcard` report an error and keep the score. The `contains` rule examines all output.
- **[Published scores](app/add_history.md#responses).** With **Publish Scores** on, `POST /api/v2/scoring/history` and **Add score** previously gave `201` during competition. They give `409 Scores of competition '<name>' are published. Turn off Publish Scores before changing scores.` This includes early publication. The restriction was in effect for agent outcomes, corrections and deletions. See [decision 0041](../.ai/decisions/0041.accepted.published-scores-refuse-every-new-score.md).
- **[Role removal](admin/users-roles-permissions.md#rules-for-administrators).** To add or remove another user's assignment with `PUT /v2/user/{id}/roles`, you must have all permissions it grants in that scope. A missing permission cancels the entire request (`403`). Rules for your own roles stay the same. See [decision 0040](../.ai/decisions/0040.accepted.no-takeover-of-stronger-accounts-roles-and-keys.md).
- **[Key revocation](security.md).** To create or revoke another user's key, you must have `MANAGE_API_KEYS` and all their permissions in its scope. Without them, `DELETE /v2/user/{userId}/api-keys/{id}` gives `403`. The rule for your own key stays the same. See [decision 0040](../.ai/decisions/0040.accepted.no-takeover-of-stronger-accounts-roles-and-keys.md).
- **[Email changes](admin/users-roles-permissions.md#signups-and-users).** If your email matches an unlinked competitor in a competition without a deletion mark, you cannot change it yourself (`409`). An authorized administrator can [link your account or change the address](admin/users-roles-permissions.md#conflict-of-interest). See [decision 0039](../.ai/decisions/0039.accepted.own-email-cant-lift-the-conflict-of-interest.md).

### Changes

#### Competition administration and results

- The [competition form](admin/running-a-competition.md) updates contacts after permission changes. A different contact or **Discard** cancels a pending role assignment. A warning identifies a failed assignment after a successful save.
- **Public Score Update Time** is optional. The form gives the limits of the `organiser` role.
- [Competition admin](admin/running-a-competition.md) loads all pages and updates the list after role changes. **Checks setup** identifies missing default agents when necessary.
- Archiving prevents concurrent edits and criterion changes. Unarchiving cannot reverse [deletion](admin/deleting-things.md). Archived competitions reject new criterion links. Deleted competitions hide the roster.
- The [chart legend](judge/recording-points.md) controls individual lines even for identical display names. Dashboard and criterion details use the same saved name.
- Publication hides **Add score** and blocks pending [score changes](admin/running-a-competition.md). After scoring closes, pending agent reports cannot change points.
- The **Checks** tab keeps the open run during refresh. If a newer run arrives, **Set points** stays unavailable until you open that run. Each new hold has one audit event.
- When a judge scores a checked criterion, an agent report for the same competitor and criterion waits. The server keeps the judge's score and returns `held` for an eligible result.
- **Delete all matching** deletes exactly the scores in the summary.
- [Deletion of a competition without scores](admin/deleting-things.md) removes holds left after the purge of deleted judge scores. These holds previously caused a generic `409`.
- The [purge](operations/maintenance.md#the-purge-of-deleted-data) continues if one competition fails. That competition stays deleted and available for recovery. Each successful purge of a competition adds a **Deleted data purged** audit entry.

#### Accounts and access

- [Remember me](security.md) can start a new session if the browser loses its session cookie in the first 150 seconds after login. After session expiry, the app opens the login page and then takes you back.
- API keys authenticate one request without a session. Existing [browser sessions](security.md) keep their IDs.
- The [role menu](admin/users-roles-permissions.md#separation-of-duties) updates all tabs after a successful change. Rejection keeps the confirmed selection. Assignment changes can disable conflicting selections. The server examines dynamic role conflicts in the two configuration sequences.
- When access changes, the app clears the displayed score history and check output. Loss of access closes **Competition admin**. Loss of restore access closes **Deleted** and clears its data.
- Users can keep their school without [permission to list schools](admin/users-roles-permissions.md).
- **Email changed** (`USER_EMAIL_CHANGED`) records previous and new addresses for each change, also to your own address.
- Before a save replaces a full set, the app loads all role assignments, role permissions, inherited roles or details. This prevents accidental empty lists.
- The admin menu groups existing pages without address changes. **Competitions** contains All competitions and Criteria. **People** contains Users, Signup approvals and Schools. **Access** contains Roles, Separation of duties and API keys. **System** contains Built-in agent and Audit log.

#### Agents and deployment

- The [Server Built-in Agent](operations/scoring-agent.md#server-built-in-agent) is off by default. With `BUILTIN_AGENT_ENABLED=true` and `--profile agent`, Compose runs it beside Arbitaja for each competition except archived or deleted competitions. It becomes the default only by explicit selection.
- Set SSH logins and host keys on **Agents** in each competition. For **Admin → System → Built-in agent**, you must have `MANAGE_BUILTIN_AGENT` (admin only). Back up the `agent-config` volume separately. The database excludes SSH keys and passwords. See [security](security.md) and [decision 0037](../.ai/decisions/0037.accepted.server-built-in-agent-holds-credentials-from-the-browser.md).
- The upgrade reserves `builtin`. Existing agents with that name become `builtin-<agent id>` and their accounts become `agent-<competition id>-builtin-<agent id>`. Keys continue to work. Update name lookups only. The server rejects competitor links to agent accounts (`403`).
- The built-in agent uses the new `-keys-dir` mode for multiple competitions with one key file each.
- Upgrade the [built-in agent and backend](operations/scoring-agent.md#how-it-runs) together. The agent keeps learned host keys across configuration changes. A request to forget another host cannot repeat an earlier removal.
- [Agents](operations/scoring-agent.md#what-it-does) send smaller batches after HTTP 413. Each proxy accepts up to 5 MiB on the agent outcomes path.
- The server replaces zero bytes in [script output](app/scoring-agents.md) with U+FFFD so it can save the batch.
- The [agent](operations/scoring-agent.md) discards obsolete queued checks and stops queued scripts on notice of closure. The server checks the current assignment before it stores pending reports.
- Quoted paths keep backslashes. The agent accepts comments in `known_hosts`. [PowerShell on Linux](operations/scoring-agent.md#powershell-on-linux) keeps empty environment variables in SSH checks, also on PowerShell 7.4.2.
- The [agent container](operations/scoring-agent.md#how-it-runs) collects terminated child processes after timeouts. Recreate existing containers. For standalone Docker, use `--init`.
- The development proxy and Swagger UI use the [configured OpenAPI path](operations/configuration.md). The production proxy blocks it under `/api`. The proxy and health checks use the configured port and base path.
- The initial admin stays active even if its name matches a sample account. The server can restart after a change to `ADMIN_USERNAME`.
