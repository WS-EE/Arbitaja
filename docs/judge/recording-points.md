# Recording and checking points

Audience: judges · Describes: `ScoringHistoryControllerV2`, `ScoringHistoryTableControllerV2`, `ScoringDashboardControllerV2`, `CheckRunControllerV2`, `HoldScoreService`, `ManageScoringHistoryService`, `app/frontend/src/components/generic/competitions/competitionShow.vue`, `competitionScoreHistory.vue`, `checks/competitionChecks.vue`, `views/competitionViews/competitionScoreChanges.vue`, `competitionChartResults.vue`, `competitionResultTabel.vue`, `competitorCriteriaResults.vue`, `components/generic/apiKeys/apiKeysCard.vue` · Checked against code: 2026-12-24

## Recording points

Arbitaja records your user ID with each score. Enter the full score for a competitor and criterion. The latest value replaces the previous one. To change 5/10 to 7/10, enter `7`. A difference of `2` would give 2/10.

| Method | Requirements |
| :--- | :--- |
| **Score history → Add score** on the competition page | You must have `RECORD_SCORING_RESULTS` in this competition (role `judge`). Select a competitor and a linked criterion. Enter the points. |
| [Personal API key](../app/add_history.md) with a script or `curl` | Create a key under **API keys** on your profile. Use the global `scorer` role or the competition's `judge` role. Judges must limit keys to their competition. The organizer can arrange a separate script account and key for checks. |
| [Scoring agent](#automatic-checks) | The criterion must have an automatic check. At the active key limit, manual [agent key renewal](../security.md#the-api-keys) returns HTTP 409. |

**Add score** and personal keys work from start to end, inclusive. [Automatic checks](#automatic-checks) can continue later. Points cannot exceed the criterion maximum. Publication stops all score changes.

Competitors cannot record or correct scores or see unpublished results in their competition, regardless of role.

## Score history and corrections

**Score history** requires `VIEW_SCORING_HISTORY` (judges, organizers and admins). Rows show time, competitor, criterion, points, maximum and author, newest first. Badges identify **Current** (counts), **Corrected** and **Outside competition time** scores.

Filter by competitor, criterion or time. Use **Show replaced** or **Show deleted** for other rows. A change to [active roles](../admin/users-roles-permissions.md#separation-of-duties) can close **Score history** or **Checks**. Reopen an available tab to load data with your current permissions.

| Action | Result or requirement |
| :--- | :--- |
| **Correct** | Judges and admins must have `EDIT_SCORING_HISTORY`. The new row keeps the original time and chart position. The previous row stays under **Show replaced**. A second correction of the same row returns `This score was corrected meanwhile. Reload and try again.` |
| **Delete** | Deletes one score with its corrections. Requires `DELETE_SCORING_RESULTS`. |
| **Delete all matching** | Deletes all scores in the summary. Requires `DELETE_SCORING_RESULTS`. Enter the current competition name. If the filter changes, reopen the summary. |
| **Restore** | Available under **Show deleted** until the purge. The server rejects a deletion or restoration that could cause a score above the maximum. |
| **Score changes** | Lists corrections, deletions and restorations with previous and new points, user and time. |

**Add score**, **Correct**, **Delete**, **Delete all matching**, **Restore** and **Set points** accept an optional **Reason** (maximum 500 characters). It appears below the row, in **Score changes** and in the audit log. Deleted rows also identify who deleted them.

Scores from checks and **Set points** keep standard output, standard error and the run ID. With `VIEW_SCORING_CHECKS`, select **Output** to see plain text below the row. Corrections show the original output (`Based on score #<id>`). Deleted rows keep their output. Agent scores before December 2026 can show `(standard error not stored)`.

**Publish Scores** hides **Add score** and prevents additions, corrections, deletions and restorations. If publication finishes first, the server rejects pending changes with HTTP 409. Archived competitions are read-only.

## Automatic checks

An agent checks each competitor in rounds. A pass gives full points. A failure gives zero. An error such as a connection failure leaves the score unchanged. After a transfer, the server verifies the current assignment before it accepts a pending report. A rejected report from the previous agent changes neither the latest run nor the score.

**Checks** requires `VIEW_SCORING_CHECKS`. Open a cell for the latest run's standard output and standard error. With `VIEW_SCORING_HISTORY`, each cell also shows the current score (`10 / 20`) or `no score`. Point to the score to see its author. A different result appears in gray (`agent: 20`) during a hold, after publication or after closure. The open panel shows `Score: …, set by …` and `Latest run: …`.

### Set or release a hold

For each action, you must have `RECORD_SCORING_RESULTS`. They work from the start until the organizer closes agent scoring, even after the end time. Published scores and archived competitions prevent the two actions (HTTP 409).

1. Open a run. The field shows the current score.
2. Enter the points, including partial points if applicable.
3. Select **Set points**. The score keeps the run output. The cell identifies who holds the criterion for this competitor. Arbitaja stores later runs without changing the score during the hold.
4. To end the hold, select **Release to agent**. If the latest points differ, Arbitaja records them immediately with the run output.

**Add score**, personal keys and corrections also start a hold on a checked criterion ([decision 0026](../../.ai/decisions/0026.accepted.a-persons-score-holds-a-checked-criterion.md)).

A refresh keeps the displayed run open. If a newer run arrives, the panel disables **Set points** until you select **Show the newer run**. If it arrives during a save, the server returns `409` and `A newer run arrived for this check. Look at its output and set the points again.`

## Checking points

Open the competition from the home page (`/competition/<id>`). The chart and results table each have a full-screen button for projection.

- **Chart** — Each line shows one competitor's total over time with a stable color and marker. Point to a legend entry to highlight its line. Select the entry to hide or show the line. IDs in parentheses distinguish identical names.
- **Results table** — The table ranks competitors by total, 20 per page. **Show all** lists everyone. Select **Criteria** for current points and maximum for each criterion (for example `7 / 10`). Open rows refresh with the chart. The same scores determine both the total and the sum of criterion points.

**Criteria** requires a login and `VIEW_SCORING_RESULTS`. Before publication, it also requires `VIEW_UNPUBLISHED_RESULTS`. Admins and others with this permission can see each current score's author. See [result visibility](../admin/running-a-competition.md#6-what-people-see-and-when).
