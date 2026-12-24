# Running a competition

Audience: admins · Describes: `app/frontend/src/components/admin/**`, `CompetitionControllerV2`, `ScoringCriterionControllerV2`, `ScoringDashboardControllerV2`, `GetScoringDashboardService`, `ScoringCompetition.isActiveAt`, `Competition.validateTimes`, `GetCompetitionService.getScoresOutsideTimes`, `addEditCompetition.vue` (the organiser option, the scores-outside confirmation), `components/generic/competitions/competitionShow.vue` (with `competitionScoreHistory.vue`, `checks/*`, `competitionLifecycleActions.vue`), `competitionChartResults.vue`, `adminCompetitionsView.vue`, `views/competitionAdmin/*`, `ManageCompetitionService` (archive, delete, restore), `CloseAgentScoringService`, `checks/builtin/*`, `views/adminViews/builtinAgent/*` · Checked against code: 2026-12-24

To use the admin panel, log in and choose **Admin** in the top bar. You need `ACCESS_ADMIN_PANEL` to open it. With `ACCESS_COMPETITION_ADMIN` you can open **Competition admin** for the competitions you manage. Each action also requires its own [permission](users-roles-permissions.md#permission-keys).

## 1. Schools

Choose **Admin → People → Schools** and add every school that competitors and users belong to. Competitors and users pick their school from this list.

## 2. Competitors

Competitors are added on the **Competitors** tab of the competition admin page (step 4). Each competitor has:

- a full name, email and school. These can be corrected later on the **Competitors** tab, even after scores were recorded.
- if the competitor is also a user (a judge, scorer or admin taking part), a **link** to that user. Competitors and users are separate records; the link joins them and can be made at any time ([decision 0035](../../.ai/decisions/0035.accepted.competitors-link-to-users-explicitly.md)). The form shows **Possible user** when a user has the same email or full name (with `VIEW_USERS`), and offers **Link**. Linking and unlinking need `MANAGE_COMPETITORS`, `ASSIGN_ROLES` and every permission that user holds. A scoring agent's account (`agent-…`) can't be linked and isn't offered: the link would make the agent a competitor and take its right to record scores. Once linked, the [conflict-of-interest rule](users-roles-permissions.md#roles-in-one-competition) keeps that person from recording or seeing unpublished results in their own competition.
- a **public display name type**, which decides what the public sees on the results and on the competition pages: the full name (`1`), the school name (`2`) or an alias (`3`). Only people with `VIEW_COMPETITORS` see a competitor's full name and alias regardless of this setting.

**What a linked competitor shows.** A linked competitor's name, email and school are the user's: the form shows them read-only, and they change on the user's profile. Before linking, the form says which fields differ and which competitions will keep the competitor's own data. Those are the competitions the competitor is already in **whose scores are published** (archived and deleted ones too): their results keep showing the competitor as they were. Every other competition, and every competition joined later, shows the user's current data. Turning Publish Scores off later doesn't change what was kept. **Unlink** removes the kept data, and every competition shows the competitor's own data again. The competitor list marks linked competitors with the username, and the user's profile lists them under **Competes as**.

If two competitors have the same display name, the results table and chart add each competitor's ID to the name. For example, the legend can show **College (#12)** and **College (#18)**. Select a legend entry to hide or show only that line.

## 3. Scoring criteria

Choose **Admin → Competitions → Criteria** and create the criteria. The ones that matter here:

- **name** and **description**: shown in results
- **total points**: the maximum score for the criterion. Recording more than this, or a negative score, is refused. The maximum must cover each score that can count in any competition. This includes earlier scores and deleted scores until the purge. A correction excludes the score that it replaces. HTTP 409 identifies the competition.
- **Manual**: only people score it; it can't have an automatic check. A criterion that a check tests can't be made manual until the check is deleted.

The same criterion can be linked to several competitions.

## 4. The competition

Choose **Admin → Competitions → All competitions → new** and fill in:

| Field | Meaning |
| :--- | :--- |
| Name | shown everywhere |
| Start Time, End Time | the competition is **running** from start to end, both included. Points can only be recorded while it is running. Both are required, and the end must be after the start. |
| Public Score Update Time (`score_showtime`) | the public score chart stops updating at this time, until the scores are published. Admins keep seeing updates until the end time. Typically this is set a little before the end, so the final standings stay hidden until the ceremony. It must be between the start and the end time (equal to the end means nothing is hidden). You can leave this field empty in the form or the API. The public chart then shows updates until the end time. |
| Publish Scores (`publish_scores`) | when on, logged-in users can see the per-criterion results, and everyone's chart runs to the end time: publishing lifts the show-time freeze. Turn it on after the ceremony. It also stops new scores, from people and from agents, until it is turned off ([decision 0041](../../.ai/decisions/0041.accepted.published-scores-refuse-every-new-score.md)), so turning it on before the end time ends scoring early. Admins can always see everything. |
| Organizer | the user responsible for the competition, shown as its contact. The name alone grants no rights. You need `VIEW_USERS` to select a user. To give that user the competition role, tick **Make this person the organiser**. This option requires `ASSIGN_ROLES`, `VIEW_ROLES` and a role named `organiser`. |

Select the contact before you select **Make this person the organiser**. If you change the contact, select **Discard** or lose a required permission, the form clears the checkbox. If you lose `VIEW_USERS`, the form shows the saved contact again. The server saves the competition before it assigns the role. If the assignment fails, the form shows a warning and the competition stays saved.

The server checks these times on every save, also when an organiser edits a competition through the API, and refuses bad ones with `400` ([../troubleshooting.md](../troubleshooting.md)). A competition saved with bad times before this check keeps working until someone saves it again.

**Moving the times of a competition that already has scores.** When you change the start or end time and save, the form first asks the server how many recorded scores would fall outside the new times. If any would, it says how many, with the first one before the new start and the last one after the new end, and asks you to confirm with **Save anyway**; **Cancel** keeps the form open. The change itself is always accepted, and nothing is deleted or moved:

- **Scores before the new start** still count in every total, but the chart starts at the start time, so the lines start above zero with no point that explains them.
- **Scores after the new end** stop counting: the chart, the totals and the per-criterion results all stop at the end time. With automatic checks they count until agent scoring is closed, as before ([decision 0028](../../.ai/decisions/0028.accepted.agent-scoring-runs-until-closed.md)). Move the end back and they count again.

The score history marks such scores **Outside competition time**. Only current scores are counted (a corrected score counts once), not deleted ones. Through the API, `GET /v2/competition/{id}/scores-outside?start_time=…&end_time=…` (`MANAGE_COMPETITIONS` in the competition) gives the same counts with the times, and the response of `PUT /v2/competition/{id}` carries `scores_before_start` and `scores_after_end`.

Saving a new competition opens its **competition admin page** (`/competition-admin/<id>`); later, **Edit** on its row in **Admin → Competitions → All competitions** opens it. Its tabs:

- **Details** (`MANAGE_COMPETITIONS` in the competition): the fields above. An organiser without `VIEW_USERS` can't change the organizer.

- **Competitors** (`MANAGE_COMPETITIONS` in the competition and the global `VIEW_COMPETITORS`; creating competitors needs `MANAGE_COMPETITORS`): add the competitors who take part, or create new ones here.
- **Criteria** (`MANAGE_SCORING_CRITERIA`): link the criteria for this competition, or create new ones. Scores are accepted only for linked criteria, and only linked criteria count towards the totals.
- **Agents** and **Checks setup**: see [Automatic checks](#automatic-checks).

The competitor and criteria keys are global, so an organiser who holds only the `organiser` role sees just the Details, Agents and Checks setup tabs.

Removing a competitor or criterion **from a competition** only removes the link. The competitor or criterion itself remains, and so do any scores already recorded.

**Judges and organisers.** Give people rights in this competition only, on their edit page under **Roles** (pick `judge` or `organiser` and the competition, **Add**, **Save Roles**):

- a `judge` records and corrects points, sees unpublished results and the score history, and Sets points over automatic checks, in this competition only
- an `organiser` edits the competition and its competitors, sees unpublished results and the score history, sets up checks and scoring agents, closes agent scoring and archives the competition. Organisers don't record, correct or delete scores ([decision 0023](../../.ai/decisions/0023.accepted.organiser-does-not-score.md)); give the same person `judge` too if they must

Someone who competes in the competition can't be given either role there, and never sees its unpublished results or records points in it, even with a global role. Details are in [users-roles-permissions.md](users-roles-permissions.md#roles-in-one-competition).

## 5. During the competition

When you publish scores, the server waits for changes that already hold the competition lock. A request still waiting for a score or history row checks publication again. It cannot change the published total.

Points are recorded as **scoring history**. Each record holds the points for one competitor on one criterion at one moment. A criterion's current score is the **latest** record, not a sum, so recording a new value for the same competitor and criterion replaces the old one.

Points come in three ways, all while the competition is running and its scores aren't published:

- **With a personal API key**, from automation or by hand with curl: `POST /api/v2/scoring/history` ([../app/add_history.md](../app/add_history.md)). Give judges the `judge` role in the competition (or the global `scorer` role) so they can create their own keys, limited to that competition; for check scripts, create a script account (see [users-roles-permissions.md](users-roles-permissions.md)).
- **With the Add score form** on the competition page, **Score history** tab (`RECORD_SCORING_RESULTS`).
- **By a scoring agent** that runs automatic checks (below).

Each score records who sent it; the **Criteria** rows and the score history show it to those who see unpublished results. Adding, correcting, deleting and restoring a score each take an optional reason (at most 500 characters), shown in the score history and in **Score changes**. A score an agent recorded keeps the run's output, and so does a correction of it: the **Output** button in the score history shows it to those who also have `VIEW_SCORING_CHECKS`. Judges correct scores in the score history; see [../judge/recording-points.md](../judge/recording-points.md).

### Automatic checks

A criterion that isn't marked manual can have one **check**: a script that tests the competitor's work and gives all or nothing. A **scoring agent**, a small program the organiser runs inside the competition network, runs every check for every competitor in rounds and reports the outcomes ([../app/scoring-agents.md](../app/scoring-agents.md), [../operations/scoring-agent.md](../operations/scoring-agent.md)).

Checks and agents are set up on the **competition admin page**, `/competition-admin/<id>`, like the competitors and criteria. It needs `ACCESS_COMPETITION_ADMIN` in the competition (admins and organisers; [decision 0031](../../.ai/decisions/0031.accepted.scopable-competition-admin-access.md)). Admins reach it with **Edit** on a competition in **Admin → Competitions → All competitions**; an organiser without the admin panel gets a **Competition admin** link in the main menu, which lists their competitions, and the pages open with the main menu rather than the admin panel's bar. The competition page's **Checks** tab links to it as **Set up checks and agents**.

The **Competition admin** list updates when you switch roles. Its search includes all competitions that you can administer, including those after the first 100.

1. **Agents** tab (`MANAGE_SCORING_AGENTS`). One form registers and edits an agent:
   - **Name**: the agent's account is named after it; renaming keeps its key working.
   - **Round interval** (2 minutes by default, at least 30 seconds), how many checks it runs at once, and **Enabled**: a disabled agent is refused at once.
   - **Allowed addresses**: CIDR ranges the agent may call from, as the backend sees it (behind a proxy, the proxy's forwarded address). Empty allows any address.
   - **Competitors**: the competitors whose own agent this is. Each competitor has at most one; the list shows which agent a competitor has now.

   The first agent registered in a competition becomes its **default agent** (the [Server Built-in Agent](#the-server-built-in-agent) never becomes it by itself). **Make default** moves that role to another agent; the default agent can't be deleted while other agents that aren't built-in exist. Copy the key after registering: it is shown once. **New key** replaces the key. **Configuration** shows the agent's `config.json` as a code block to copy or download, with an SSH login entry for every target host its checks use, for the operator to fill in ([../operations/scoring-agent.md](../operations/scoring-agent.md)).
2. **Checks setup** tab (`MANAGE_SCORING_CHECKS`):
   - **Target hosts**: a name (`web`), an address with placeholders (`10.0.{{team}}.10`) and optionally a jump host (`jump-{{team}}.ws.ee`).
   - **Scripts**: a name, an interpreter (`bash`, `sh`, `python3`, `powershell`, `cmd`, `pwsh`) and the body. The form shows how the chosen interpreter reads the values, and an example to insert (see [Writing check scripts](#writing-check-scripts)).
   - **Checks**: the criterion, the script, the target host (optional for `local`: without one the script gets an empty `ARB_TARGET`), `ssh` (run on the target) or `local` (run on the agent host), the match rule (`exit_code`, `exact`, `contains`, `wildcard`, `regex`, each explained under the field) and the expected output (placeholders allowed), the timeout (30 s by default, at most 300) and the **agent** that runs it:
     - **Competitor's agent** (the default): each competitor's own agent, or the default agent for competitors without one. Use it for one agent per competitor's network.
     - **Default agent**: always the competition's default agent, for checks run from one central place.
     - **a named agent**: always that agent.

     **Checks setup** warns you when a check needs a default agent and the competition has none. For **Competitor's default agent**, this affects only competitors without their own agent. Select an agent for the check or use **Make default** on the **Agents** tab. See [decision 0032](../../.ai/decisions/0032.accepted.check-agent-modes-and-default-agent.md) and [decision 0038](../../.ai/decisions/0038.accepted.built-in-agent-is-never-default-by-itself.md).
   - **Competitor variables**: for each competitor, pairs such as `team=7 domain=team7.ws.ee`. The list names every competitor whose variables can't fill a host or expected output; that competitor isn't checked.
3. The competition page's **Checks** tab (`VIEW_SCORING_CHECKS`) shows each competitor's latest run per check: pass, fail or error, and when. With `VIEW_SCORING_HISTORY` a cell shows the recorded score, and the agent's points beside it when they differ (a held score, or a newer run that changed nothing). Open a cell for the script's output.

A pass gives the criterion's total points, a fail 0, and an **error** (the agent couldn't reach the machine) changes nothing. A score is recorded only when the points change. Whoever can edit checks can run commands on the agent host and on competitors' machines, so every change is in the audit log, with the script's SHA-256, and people competing in the competition can't hold these keys there.

#### The Server Built-in Agent

Where the server runs it (`BUILTIN_AGENT_ENABLED`, [../operations/scoring-agent.md](../operations/scoring-agent.md#server-built-in-agent)), every competition that isn't archived or deleted lists the **Server Built-in Agent** on its Agents tab, marked **built-in**. It runs on the Arbitaja server: it reaches only what the server reaches, and `local` checks run there (as an unprivileged user).

- It runs nothing until chosen: **Make default**, a check naming it, or competitors whose own agent it is. Until then the tab says "Not used: choose it as the default agent or for a check".
- **Edit** changes its round interval, how many checks run at once, **Enabled** (disable it to stop it in this competition) and its competitors. It can't be renamed, deleted, given a new key or limited to addresses, and has no **Configuration**: the backend manages its key and configuration.
- **SSH logins**, below the agents table (`MANAGE_SCORING_AGENTS`): the competition's default login and default jump login, and a login per target host (with its jump host's when the host has one): user, port, a private key (paste or upload; unencrypted OpenSSH or PEM, at most 16 KB, no passphrase) and a password. **The agent uses** shows, per host, which login it will take and where each part comes from (the host's own, the competition's default, or the server's default if an admin allows this competition), and names hosts with no usable login. A key or password is never shown again after saving: the page shows "set", the key's fingerprint, when and by whom; **Replace** and **Remove** change it. Users and ports are saved with **Save users, ports and host key checking**.
- **Host key checking**: the server's setting, `accept-new` (learn a new host's key, refuse a changed one) or `strict` (only the keys listed).
- **Known host keys** shows the keys that the agent learned. After a rebuild, select **Forget** for the applicable host and fingerprint. In `accept-new` mode, the next connection learns the key again. A request for another host leaves this key in place. For `strict` mode, enter the key manually with a line from `ssh-keyscan`.

Admins with `MANAGE_BUILTIN_AGENT` see **Admin → System → Built-in agent**: whether it runs (its most recent poll and version), the server-wide host key checking (`off` is offered only here), the server's default login and default jump login, and which competitions may use those default logins (none until allowed: whoever sets up checks in an allowed competition can point the default key at any address the server reaches).

**Judges** can Set points over a check and later Release it back to the agent, on the competition page's Checks tab ([../judge/recording-points.md](../judge/recording-points.md)).

**Agents keep marking after the end time**, for final marking on machines competitors can no longer reach. Cut competitors' access at the end time, then **Close agent scoring** on the competition admin page's Agents tab once the final round has run; the Agents tab and the competition page's Checks tab remind you while it is open after the end. It can be reopened ([decision 0028](../../.ai/decisions/0028.accepted.agent-scoring-runs-until-closed.md)). **Publishing the scores stops agent scoring** too, as it stops scores from people: outcomes are then stored but record nothing, and the competition form warns about this while agent scoring is open.

### Writing check scripts

A script never gets competitors' names or emails. The agent passes these values as environment variables, the same way for `local` and `ssh` checks:

| Value | bash, sh | python3 | powershell, pwsh | cmd |
| :--- | :--- | :--- | :--- | :--- |
| the target host's address | `$ARB_TARGET` | `os.environ["ARB_TARGET"]` | `$env:ARB_TARGET` | `%ARB_TARGET%` |
| the competitor's id | `$ARB_COMPETITOR_ID` | `os.environ["ARB_COMPETITOR_ID"]` | `$env:ARB_COMPETITOR_ID` | `%ARB_COMPETITOR_ID%` |
| the competitor variable `team` | `$ARB_VAR_TEAM` | `os.environ["ARB_VAR_TEAM"]` | `$env:ARB_VAR_TEAM` | `%ARB_VAR_TEAM%` |
| the check's arguments | `$1`, `$2`, … | `sys.argv[1:]` | `$args[0]`, … | `%~1`, `%~2`, … |

A variable's name is upper-cased after `ARB_VAR_`. Placeholders such as `{{team}}` are filled only in target hosts and the expected output, not in the script body: read the variable instead.

On Windows targets:

- **cmd** gets each argument in double quotes, so `--port=8080` and `a,b` stay one argument: read them with `%~1` (`%1` keeps the quotes). Arguments may hold only letters, digits and `_ . : / = , @ + -`, and no value may hold a double quote or a line break; a check that breaks this reports `error`.
- **cmd** reads its script and values in the Windows code page (OEM, for example 437 or 850): characters outside it, such as `✓` or typographic quotes, change. Use `powershell` for other text.
- **Output** of Windows programs arrives in that code page too, so compare ASCII text: an expected output with `ä` or `õ` doesn't match what `Write-Output` prints there.
- A variable with an empty value isn't set at all, so test it with `if (-not $env:ARB_VAR_TEAM)` or `if not defined ARB_VAR_TEAM`.

Choose the match rule by what the script reports:

- **exit_code**: the script exits with 0 to pass, for example `curl -fsS --max-time 5 "http://$ARB_VAR_DOMAIN/" > /dev/null`.
- **exact**, **contains**, **wildcard**: the script prints something, compared with the expected output, for example a PowerShell `$env:COMPUTERNAME` with the expected output `team{{team}}`.
- **regex**: the output, without its final line breaks, must match an RE2 expression.

The exact rules are in [../app/scoring-agents.md](../app/scoring-agents.md#match-rules).

Examples, one per interpreter. A `local` check runs on the agent host, an `ssh` check on the target host:

- `bash` or `sh`, `local`, rule `exit_code`: passes when the competitor's web server answers on their domain (variable `domain`).

  ```bash
  curl -fsS --max-time 5 "http://$ARB_VAR_DOMAIN/" > /dev/null
  ```

- `bash`, `ssh`, rule `exact`, expected output `team{{team}}`: the file the competitor had to create holds their team name.

  ```bash
  cat /etc/team
  ```

- `python3`, `local`, rule `exit_code`: port 443 of the target answers.

  ```python
  import os, socket
  socket.create_connection((os.environ["ARB_TARGET"], 443), timeout=5).close()
  ```

- `powershell` or `pwsh`, `ssh`, rule `exact`, expected output `TEAM{{team}}`: the Windows machine has the right name.

  ```powershell
  $env:COMPUTERNAME
  ```

- `cmd`, `ssh`, rule `exact`, expected output `team{{team}}`: a file on the Windows machine.

  ```bat
  @echo off
  type C:\team.txt
  ```

## 6. What people see, and when

The competition page (`/competition/<id>`) shows a score-over-time chart and a results table ranked by total. For those allowed, each row of the table has a **Criteria** button that opens the competitor's current points per criterion. The table shows 20 competitors per page; **Show all** above it lists everyone, also in full screen, and the browser remembers the choice.

```mermaid
---
title: Competition timeline and what non-admins see
---
graph TB
    Setup["🔧 Setup<br/>schools, criteria, competition, competitors"]
    Start["🏗️ start_time<br/>points accepted from here"]
    Showtime["📱 score_showtime<br/>public chart stops updating<br/>until publishing"]
    End["🏗️ end_time<br/>points refused from here<br/>admins' chart stops"]
    Publish["📱 publish_scores on<br/>everyone sees the final chart,<br/>logged-in users see per-criterion results"]

    Setup --> Start
    Start -->|"scores recorded"| Showtime
    Showtime -->|"scores still recorded,<br/>hidden from non-admins"| End
    End -->|"any time, by an admin"| Publish

    classDef step fill:#f8f9fa,stroke:#495057,stroke-width:2px
    classDef time fill:#f8f9fa,stroke:#01579b,stroke-width:3px
    classDef view fill:#f8f9fa,stroke:#20a39e,stroke-width:2px

    class Setup step
    class Start,End time
    class Showtime,Publish view
```

| Viewer | Score chart | Per-criterion results |
| :--- | :--- | :--- |
| Not logged in | yes, up to `score_showtime` (or the end time if no show time is set); once `publish_scores` is on, up to the end time, or with automatic checks the close of agent scoring | no |
| Logged in, without `VIEW_UNPUBLISHED_RESULTS` | the same as not logged in | only once `publish_scores` is on, and only with `VIEW_SCORING_RESULTS` (the default `user` role has it) |
| Logged in with `VIEW_UNPUBLISHED_RESULTS` (the `admin` role has it) | yes, up to the end time; with automatic checks, up to the close of agent scoring (the present while it is open) | always, with `VIEW_SCORING_RESULTS` |

The chart, the results table's totals and the per-criterion results always count the same scores for the same viewer, so a row's total equals the sum of its criteria. Until `publish_scores` is on, the public sees the chart frozen at `score_showtime` and no per-criterion results; once it is on, everyone sees the final results everywhere.

### Showing results at the venue

To show the results on a projector or a large screen, open the competition page and click the full-screen button (⛶) on the chart or on the results table. That part then fills the screen with larger text. The auto-refresh controls are hidden in full screen, but refreshing keeps going with the settings chosen before, so set **Auto refresh** first. Press Esc, or the button again, to leave full screen.

Each competitor's line has its own colour, marker shape and, past ten competitors, dash style, so lines stay apart with up to 20 competitors, and the colours stay the same when the chart refreshes. Hover over a name in the legend to highlight that competitor's line.

## 7. After the competition

```mermaid
---
title: A competition's lifecycle
---
graph TB
    Running["🏗️ Running<br/>scores recorded and corrected"]
    Ended["⏱️ Ended, not published<br/>corrections and deletes allowed"]
    Published["📱 Published<br/>scores locked"]
    Archived["🗄️ Archived<br/>read-only"]
    Deleted["🗑️ Deleted<br/>hidden, restorable"]
    Purged["❌ Purged<br/>gone for good"]

    Running -->|"end time"| Ended
    Running -->|"Publish Scores on (early)"| Published
    Ended -->|"Publish Scores on"| Published
    Published -->|"Publish Scores off"| Ended
    Published -->|"Archive"| Archived
    Archived -->|"Unarchive (admin)"| Published
    Archived -->|"Delete (admin)"| Deleted
    Deleted -->|"Restore (admin)"| Archived
    Deleted -->|"after the retention"| Purged

    classDef step fill:#f8f9fa,stroke:#495057,stroke-width:2px
    classDef locked fill:#f8f9fa,stroke:#01579b,stroke-width:3px
    classDef gone fill:#f8f9fa,stroke:#c92a2a,stroke-width:2px

    class Running,Ended step
    class Published,Archived locked
    class Deleted,Purged gone
```

- With automatic checks, **close agent scoring** once the final round has run (section 5).
- Turn on **Publish Scores** when results may be shown. From then on scores can't be added, corrected or deleted: turn Publish Scores off first if something must be fixed.
- **Archive** (`ARCHIVE_COMPETITIONS`, admins and organisers) under **Archive or delete** on the competition admin page's **Details** tab, once it has ended and its scores are published. An archived competition stays visible with an **Archived** badge, and its times, name, Publish Scores, competitors, criteria links, scores, checks and agents can't change. Role assignments can, so access can still be reviewed. **Unarchive** is for admins only (`UNARCHIVE_COMPETITIONS`).
- **Delete** is available on **Details** and **All competitions**. Type the competition name on either screen. Deletion of a competition without scores is permanent. One with scores must be archived first, and deleting it needs the global `MANAGE_COMPETITIONS` and `DELETE_SCORING_RESULTS` (admins) and its typed name. It disappears at once from every page, but **Admin → Competitions → All competitions → Deleted** (`RESTORE_COMPETITIONS`) lists it, with its score count and purge date, and **Restore** brings it back archived. After `DELETED_DATA_RETENTION_DAYS` (90 by default) the daily purge removes it for good, with its scores and everything only it used. See [deleting-things.md](deleting-things.md) and [decision 0024](../../.ai/decisions/0024.accepted.scores-deleted-only-through-the-lifecycle.md).
- If someone archives a competition while you are editing it or linking a criterion, the server finishes one change first. If the archive finishes first, the server refuses your change (409). Reload the competition to see its current state.
- API keys limited to an archived or deleted competition are refused there but not revoked.
