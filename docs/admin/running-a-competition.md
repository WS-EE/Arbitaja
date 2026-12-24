# Running a competition

Audience: admins · Describes: `app/frontend/src/components/admin/**`, `CompetitionControllerV2`, `ScoringCriterionControllerV2`, `ScoringDashboardControllerV2`, `GetScoringDashboardService`, `ScoringCompetition.isActiveAt`, `Competition.validateTimes`, `GetCompetitionService.getScoresOutsideTimes`, `addEditCompetition.vue` (the organiser option, the scores-outside confirmation), `components/generic/competitions/competitionShow.vue` (with `competitionScoreHistory.vue`, `checks/*`, `competitionLifecycleActions.vue`), `competitionChartResults.vue`, `adminCompetitionsView.vue`, `views/competitionAdmin/*`, `ManageCompetitionService` (archive, delete, restore), `CloseAgentScoringService`, `checks/builtin/*`, `views/adminViews/builtinAgent/*` · Checked against code: 2026-12-24

After login, select **Admin** in the top bar (`ACCESS_ADMIN_PANEL`). **Competition admin** opens your competitions (`ACCESS_COMPETITION_ADMIN`). Each action requires its own [permission](users-roles-permissions.md#permission-keys).

## 1. Schools

Open **Admin → People → Schools**. Add each school that competitors and users can select.

## 2. Competitors

Use **Competitors** on the [competition admin page](#competition-admin-page). Enter each competitor's full name, email and school. You can correct an unlinked competitor's name and email here, even after scoring. To change their school, use the API.

The **public display name type** controls the name on competition and results pages. Select full name (`1`), school (`2`) or alias (`3`). Only viewers with `VIEW_COMPETITORS` can always see the full name and alias. The results table and chart add IDs for identical names, such as **College (#12)** and **College (#18)**. Select a legend entry to hide or show that line.

### Links to users

Competitors and users have separate records. You can link a competitor to a user at any time, even if the user is a judge, scorer or admin ([decision 0035](../../.ai/decisions/0035.accepted.competitors-link-to-users-explicitly.md)). With this [conflict of interest](users-roles-permissions.md#roles-in-one-competition), the user cannot record scores or see unpublished results in that competition. The form excludes agent accounts (`agent-…`). The server rejects links to them (403) because a linked agent cannot score.

**Link** and **Unlink** require `MANAGE_COMPETITORS`, `ASSIGN_ROLES` and all the user's global permissions. With `VIEW_USERS`, **Possible user** shows matches by email or full name. Before you select **Link**, check the preview of differences and affected competitions.

- Existing memberships with published scores retain competitor data that differs from the user profile, even in archived or deleted competitions. Later changes to **Publish Scores** do not affect this data.
- All other competitions (also new memberships) use the user's current name, email and school. Change these read-only competitor fields on the user profile.
- The competitor list shows the linked username. The profile lists linked competitors under **Competes as**.
- **Unlink** removes retained data. All competitions show the competitor's own data again.

## 3. Scoring criteria

Create criteria under **Admin → Competitions → Criteria**. Several competitions can use one criterion.

- **Name** and **description** appear in results.
- **Total points** sets the maximum. Scores must be between zero and this maximum. The maximum must cover all scores that can count in any competition. This includes earlier scores and deleted scores until the purge. A correction excludes the score it replaces. HTTP 409 identifies the competition if a score exceeds the proposed maximum.
- **Manual** permits only people to score. If the criterion has an automatic check, delete it first.

## 4. The competition

Open **Admin → Competitions → All competitions → new**.

| Field | Function |
| :--- | :--- |
| Name | Identifies the competition on all pages. |
| Start Time, End Time | You must set the two times. The end must follow the start. The competition runs between these times, inclusive. **Add score** and personal keys work only during this period. |
| Public Score Update Time (`score_showtime`) | Public updates stop at this time until publication. Admins continue to see updates. The time must be in the competition period. For example, select a time shortly before the end to hide final results until the ceremony. An empty field (form or API) or the end time permits updates through the end. |
| Publish Scores (`publish_scores`) | Removes the public cutoff and gives authorized users [criterion results](#6-what-people-see-and-when). Publish after the ceremony. Early publication stops new scores from people and agents immediately until you clear this option ([decision 0041](../../.ai/decisions/0041.accepted.published-scores-refuse-every-new-score.md)). |
| Organizer | Contact only. Selection requires `VIEW_USERS` and grants no permissions. |

### Organizer role

1. Select the contact.
2. To assign the competition role, select **Make this person the organiser**. This requires `ASSIGN_ROLES`, `VIEW_ROLES` and a role named `organiser`.
3. Save the competition. The server then assigns the role. If assignment fails, the form shows a warning. The competition stays saved.

A contact change, **Discard** or loss of a required permission clears the checkbox. Loss of `VIEW_USERS` restores the saved contact on the form.

### Time changes

The server checks times on each save. This includes API requests from organizers. Invalid times return [HTTP `400`](../troubleshooting.md#competition-times-and-results). Older competitions with invalid times work until the next save.

Before a start or end time change, the form requests the count of scores outside the proposed times. The count excludes deleted and replaced rows. Each correction chain counts once. If applicable, the form shows the count, earliest score before the start and latest score after the end. Select **Save anyway** to confirm. **Cancel** keeps the form open.

These scores do not block a valid time change. They keep their times and the **Outside competition time** badge identifies them.

- Earlier scores continue to count. The chart starts at the new start time, so lines can start above zero without a visible score.
- Later scores stop counting in the chart, totals and criterion results. They count again if you extend the end time. With checks, [agent scoring](../../.ai/decisions/0028.accepted.agent-scoring-runs-until-closed.md) can extend the cutoff until closure.

`GET /v2/competition/{id}/scores-outside?start_time=…&end_time=…` returns the counts and times with `MANAGE_COMPETITIONS` in the competition. `PUT /v2/competition/{id}` returns `scores_before_start` and `scores_after_end`.

### Competition admin page

When you save a new competition, the app opens `/competition-admin/<id>`. To return, use **Edit** under **Admin → Competitions → All competitions** or **Set up checks and agents** on **Checks**. Access requires `ACCESS_COMPETITION_ADMIN` in the competition ([decision 0031](../../.ai/decisions/0031.accepted.scopable-competition-admin-access.md)).

Without the admin panel, organizers use **Competition admin** in the main menu. This menu stays visible on their pages. The list updates after role changes. Search covers all accessible competitions, also after the first 100.

| Tab | Permissions and actions |
| :--- | :--- |
| **Details** | `MANAGE_COMPETITIONS` in this competition. The organizer field also requires `VIEW_USERS` for changes. |
| **Competitors** | `MANAGE_COMPETITIONS` in this competition and global `VIEW_COMPETITORS` to add existing competitors. Creation requires `MANAGE_COMPETITORS`. |
| **Criteria** | Global `MANAGE_SCORING_CRITERIA` to create or link criteria. Only linked criteria accept scores and count toward totals. |
| **Agents**, **Checks setup** | See [Automatic checks](#automatic-checks). |

With only `organiser`, you see **Details**, **Agents** and **Checks setup**. When you remove a competitor or criterion from a competition, you remove only the link. The records and scores remain.

### Judges and organizers

Under **Roles** on the user's edit page, select the role and competition. Select **Add**. Select **Save Roles**. The two roles can view history and unpublished results in that competition.

- `judge` can record and correct scores and use **Set points** for automatic checks.
- `organiser` can change the competition and competitor assignments, configure checks and agents, close agent scoring and archive the competition. This role cannot record, correct or delete scores ([decision 0023](../../.ai/decisions/0023.accepted.organiser-does-not-score.md)). Assign `judge` too if the organizer must score.

[Competitors](users-roles-permissions.md#roles-in-one-competition) cannot receive either role there. They cannot see unpublished results or score there, even with global roles.

## 5. During the competition

**Scoring history** records time, author and points for each competitor and criterion. The latest value replaces the previous one. Publication waits for changes that hold the competition lock. Requests that wait for a score or history row check publication again. They cannot change published totals.

| Source | How to record points |
| :--- | :--- |
| Personal API key | Use `POST /api/v2/scoring/history` from a script or curl ([API guide](../app/add_history.md)). Give judges `judge` in this competition or global `scorer` to create their own competition keys. For check scripts, create a [script account](users-roles-permissions.md#signups-and-users). |
| Competition page | Use **Score history → Add score** (`RECORD_SCORING_RESULTS`). |
| Scoring agent | Use [automatic checks](#automatic-checks). |

Authorized viewers see authors in **Criteria** and **Score history**. Additions, corrections, deletions and restorations accept a reason (maximum 500 characters). **Score history** and **Score changes** show it. Agent scores and corrections keep the run output. **Output** also requires `VIEW_SCORING_CHECKS`. See the [judge's guide](../judge/recording-points.md) for corrections.

### Automatic checks

Each criterion without **Manual** can have one check. A [scoring agent](../operations/scoring-agent.md) runs assigned checks for each competitor in rounds and [reports outcomes](../app/scoring-agents.md). A standalone agent runs in the competition network.

**Check editors can run commands on the agent host and competitors' machines.** The audit log records changes and script SHA-256 values. Competitors cannot hold check permissions in their competition.

#### Agent settings

Use **Agents** (`MANAGE_SCORING_AGENTS`) to register or edit an agent.

| Field | Function |
| :--- | :--- |
| **Name** | Determines the account name. A rename keeps the key valid. |
| **Round interval** | Default 2 minutes, minimum 30 seconds. Set the number of simultaneous checks separately. |
| **Enabled** | If you disable an agent, the server blocks its access immediately. |
| **Allowed addresses** | CIDR ranges as the backend sees them. For a proxy, include the forwarded address. An empty list permits any address. |
| **Competitors** | Select competitors who use this agent as their default. The list shows the current agent, at most one for each competitor. |

Decision 0038 specifies the first registered standalone agent as the default. The [Server Built-in Agent](#the-server-built-in-agent) cannot become the default automatically.

Use **Make default** to select a different agent. If you select the built-in agent first, registration keeps your selection. You cannot delete the default while another standalone agent exists.

Copy the key at registration. It appears once. **New key** issues a replacement. In **Configuration**, you can copy or download `config.json`. The [operator](../operations/scoring-agent.md) completes the SSH login for each target host that the agent uses.

#### Check settings

Open **Checks setup** (`MANAGE_SCORING_CHECKS`).

1. Under **Target hosts**, enter a name (`web`), address (`10.0.{{team}}.10`) and optional jump host (`jump-{{team}}.ws.ee`).
2. Under **Scripts**, enter the name, interpreter (`bash`, `sh`, `python3`, `powershell`, `cmd`, `pwsh`) and body. The form shows how the interpreter reads values and supplies an [example](#writing-check-scripts).
3. Under **Checks**, select the criterion and script.
4. Select `ssh` for the target host or `local` for the agent host. A target host is optional for `local`. Without one, `ARB_TARGET` is empty.
5. Select a match rule (`exit_code`, `exact`, `contains`, `wildcard` or `regex`). The field explains each rule.
6. Enter the applicable expected output. If necessary, include placeholders.
7. Set the timeout (default 30 seconds, maximum 300).
8. Select the agent from the options below.
9. Under **Competitor variables**, enter pairs for each competitor, such as `team=7 domain=team7.ws.ee`. The list identifies competitors with missing values for hosts or expected output. The agent skips those checks.

| Agent option | Selection |
| :--- | :--- |
| **Competitor's default agent** (initial setting) | The competitor's agent if set. If absent, the competition default. Use for separate competitor networks. |
| **Competition's default agent** | One central agent for all competitors. |
| Named agent | Always the specified agent. |

**Checks setup** warns if the competition lacks a necessary default. For the first option, this affects only competitors without their own agent. Select an agent for the check or use **Make default** under **Agents**. See [decision 0032](../../.ai/decisions/0032.accepted.check-agent-modes-and-default-agent.md) and [decision 0038](../../.ai/decisions/0038.accepted.built-in-agent-is-never-default-by-itself.md).

#### The Server Built-in Agent

With [`BUILTIN_AGENT_ENABLED`](../operations/scoring-agent.md#server-built-in-agent), each competition outside the archive and deletion lists shows this agent under **Agents** with a **built-in** badge. It can reach only addresses available from the Arbitaja server. An unprivileged user runs `local` checks there.

- To activate it, select **Make default**, name it in a check or assign competitors. Until you select it, the tab shows “Not used: choose it as the default agent or for a check”.
- **Edit** changes interval, concurrency, **Enabled** and competitor assignments. Disable it to stop checks in this competition. You cannot rename it, delete it, renew its key or restrict addresses. The backend manages keys and configuration. There is no **Configuration** button.
- The **SSH logins** section below the table requires `MANAGE_SCORING_AGENTS`. Set competition defaults for targets and jump hosts or individual logins for either. Each login supports a user, port, password and unencrypted OpenSSH or PEM private key (maximum 16 KB, no passphrase). Paste or upload the key.
- **The agent uses** identifies missing logins and the source of each value. Host settings take priority over competition defaults, then permitted server defaults. After a save, only “set”, the key fingerprint, time and author appear. Use **Replace** or **Remove** for secrets. Select **Save users, ports and host key checking** for users and ports.
- **Host key checking** accepts the server setting, `accept-new` (learn new keys, reject changes) or `strict` (listed keys only).
- **Known host keys** lists learned keys. After a rebuild, select **Forget** for the applicable host and fingerprint. Other host requests leave this key intact. In `accept-new` mode, the next connection learns the key again. For `strict`, enter a line from `ssh-keyscan` manually.

Under **Admin → System → Built-in agent**, `MANAGE_BUILTIN_AGENT` gives access to poll time, version and server settings. Only this page offers `off` for host key checking. Set default logins for targets and jump hosts here. By default, no competition can use them. If you grant access, check editors there can direct the default key to any address the server can reach.

#### Check results and final round

**Checks** (`VIEW_SCORING_CHECKS`) shows the latest outcome and time for each competitor and check. Open a cell for script output. With `VIEW_SCORING_HISTORY`, cells show scores and any different agent points, for example during a hold.

A pass gives full points. A failure gives zero. An error such as a connection failure leaves points unchanged. Only changes generate scores. [Judges](../judge/recording-points.md#automatic-checks) can use **Set points** and **Release to agent**.

Agent scoring continues after the end time for final checks. **Agents** and **Checks** show reminders while it stays open.

1. At the end time, remove competitor access to the machines.
2. After the final round, select **Close agent scoring** on **Agents**. You can [reopen scoring](../../.ai/decisions/0028.accepted.agent-scoring-runs-until-closed.md).

Publication stops agent scoring. The server keeps the outcomes and leaves scores unchanged. The competition form warns you while agent scoring is open.

### Writing check scripts

The agent supplies the same environment variables for `local` and `ssh`. Scripts do not receive competitor names or emails.

| Value | bash, sh | python3 | powershell, pwsh | cmd |
| :--- | :--- | :--- | :--- | :--- |
| the target host's address | `$ARB_TARGET` | `os.environ["ARB_TARGET"]` | `$env:ARB_TARGET` | `%ARB_TARGET%` |
| the competitor's id | `$ARB_COMPETITOR_ID` | `os.environ["ARB_COMPETITOR_ID"]` | `$env:ARB_COMPETITOR_ID` | `%ARB_COMPETITOR_ID%` |
| the competitor variable `team` | `$ARB_VAR_TEAM` | `os.environ["ARB_VAR_TEAM"]` | `$env:ARB_VAR_TEAM` | `%ARB_VAR_TEAM%` |
| the check's arguments | `$1`, `$2`, … | `sys.argv[1:]` | `$args[0]`, … | `%~1`, `%~2`, … |

Variable names after `ARB_VAR_` use uppercase. Placeholders such as `{{team}}` apply only to target hosts and expected output. Read the variable in the script body.

#### Windows targets

- `cmd` receives each argument in double quotes. Thus `--port=8080` and `a,b` each stay one argument. Use `%~1` to remove quotes. `%1` keeps them.
- For `cmd`, use only letters, digits and `_ . : / = , @ + -` in arguments. Other characters in arguments cause `error`. Values with double quotes or line breaks also cause `error`.
- `cmd` reads scripts and values in the OEM code page (for example 437 or 850). Unsupported characters such as `✓` and typographic quotes change. Use `powershell` for other text.
- Windows output uses that code page too. Compare ASCII text. Expected `ä` or `õ` does not match `Write-Output` there.
- Windows omits empty variables. Check with `if (-not $env:ARB_VAR_TEAM)` or `if not defined ARB_VAR_TEAM`.

#### Match rules and examples

`exit_code` requires exit code zero. `exact`, `contains` and `wildcard` compare printed and expected output. `regex` matches output without final line breaks against an RE2 expression. See [match rules](../app/scoring-agents.md#match-rules).

- `bash` or `sh`, `local`, `exit_code`. The competitor's web server responds on its `domain`.

  ```bash
  curl -fsS --max-time 5 "http://$ARB_VAR_DOMAIN/" > /dev/null
  ```

- `bash`, `ssh`, `exact`. The file must contain `team{{team}}`.

  ```bash
  cat /etc/team
  ```

- `python3`, `local`, `exit_code`. The target responds on port 443.

  ```python
  import os, socket
  socket.create_connection((os.environ["ARB_TARGET"], 443), timeout=5).close()
  ```

- `powershell` or `pwsh`, `ssh`, `exact`. The Windows computer name (`$env:COMPUTERNAME`) must match `TEAM{{team}}`.

  ```powershell
  $env:COMPUTERNAME
  ```

- `cmd`, `ssh`, `exact`. The Windows file must contain `team{{team}}`.

  ```bat
  @echo off
  type C:\team.txt
  ```

## 6. What people see, and when

The competition page (`/competition/<id>`) shows scores over time and ranks competitors by total. The table shows 20 competitors on each page. **Show all** includes everyone, even in full screen. The browser remembers this setting. **Criteria** opens current points for each criterion for authorized viewers.

The diagram shows normal updates without automatic checks. Personal scoring includes the end time. The permission table below gives the exceptions.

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

| Viewer | Chart cutoff | Results for each criterion |
| :--- | :--- | :--- |
| No login | `score_showtime` or the end time if empty. With `publish_scores` on, end of scoring. | None |
| Login without `VIEW_UNPUBLISHED_RESULTS` | Same as public chart | After publication with `VIEW_SCORING_RESULTS` (default `user` role) |
| Login with `VIEW_UNPUBLISHED_RESULTS` (includes `admin`) | End of scoring | Always with `VIEW_SCORING_RESULTS` |

Without checks, scoring ends at the end time. With checks, results include updates until agent scoring closes or the end time, whichever comes later. Open agent scoring includes all updates so far. The chart, table and criterion results use the same cutoff for each viewer. Each total equals the sum of criterion points.

### Showing results at the venue

1. Set **Auto refresh** before projection. Refresh continues in full screen with controls hidden.
2. Select ⛶ on the chart or table for larger text in full screen.
3. Press Esc or select ⛶ again to exit.

Each line has a color, marker and, after ten competitors, dash style. Up to 20 lines stay distinct. Colors remain stable on refresh. Point to a legend name to highlight its line.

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

1. For automatic checks, [close agent scoring](#check-results-and-final-round) after the last round.
2. Turn on **Publish Scores** when results can be public. Before additions, corrections or deletions, turn it off.
3. After the end time and publication, select **Archive** under **Details → Archive or delete** (`ARCHIVE_COMPETITIONS`, admins and organizers).

An **Archived** competition remains visible. Archiving locks times, name, publication, competitors, criterion links, scores, checks and agents. You can review and change role assignments after the archive. **Unarchive** requires `UNARCHIVE_COMPETITIONS` (admins).

If archiving finishes before an edit or criterion link, the server rejects the change (409). Reload the competition. Archive and soft deletion do not revoke keys for that competition. The server rejects those keys there.

**Delete** appears on **Details** and **All competitions**. Enter the competition name on either page.

- Without scores, deletion is permanent.
- With scores, archive first. Deletion requires global `MANAGE_COMPETITIONS` and `DELETE_SCORING_RESULTS` (admins). Only **Admin → Competitions → All competitions → Deleted** (`RESTORE_COMPETITIONS`) then lists the competition with its score count and purge date. **Restore** returns it archived.

After `DELETED_DATA_RETENTION_DAYS` (default 90), the daily purge permanently removes the competition, scores and data that only this competition used. See [deletion rules](deleting-things.md) and [decision 0024](../../.ai/decisions/0024.accepted.scores-deleted-only-through-the-lifecycle.md).
