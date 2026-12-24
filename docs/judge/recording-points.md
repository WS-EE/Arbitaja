# Recording and checking points

Audience: judges · Describes: `ScoringHistoryControllerV2`, `ScoringHistoryTableControllerV2`, `ScoringDashboardControllerV2`, `CheckRunControllerV2`, `HoldScoreService`, `ManageScoringHistoryService`, `app/frontend/src/components/generic/competitions/competitionShow.vue`, `competitionScoreHistory.vue`, `checks/competitionChecks.vue`, `views/competitionViews/competitionScoreChanges.vue`, `competitionChartResults.vue`, `competitionResultTabel.vue`, `competitorCriteriaResults.vue`, `components/generic/apiKeys/apiKeysCard.vue` · Checked against code: 2026-12-24

## Recording points

Points reach Arbitaja in three ways:

- **With the Add score form** on the competition page, **Score history** tab: competitor, criterion (only those linked to the competition) and points, up to the criterion's maximum. You need `RECORD_SCORING_RESULTS` in the competition (the `judge` role has it).
- **With a personal API key**, from a script or `curl`: [../app/add_history.md](../app/add_history.md). Create your own key on your profile page (**API keys**); you need the global `scorer` role, or the `judge` role in a competition. A judge must limit the key to their competition. For a check script, the organiser can set up a script account with its own key.
- **From a scoring agent**, for criteria with an automatic check ([Automatic checks](#automatic-checks)). The limit on active keys also applies to [agent key renewal](../security.md#the-api-keys). At the limit, manual renewal returns HTTP 409.

Scores you record are recorded as yours. Things to know:

- **Send the full score, not a difference.** The latest value for a competitor and criterion **replaces** the previous one. To award 7 out of 10 after an earlier 5, send `7`, not `2`.
- **Only while the competition runs.** Scores are accepted only between its start and end time, and not while its scores are published. Automatic checks are the exception (see below).
- **Limits.** Points can't exceed the criterion's total points.
- Nobody can record, correct or see unpublished results in a competition they compete in, whatever their roles.

## Score history and corrections

Changing your [active roles](../admin/users-roles-permissions.md#separation-of-duties) can close **Score history** or **Checks**. Reopen an available tab to load its data with your current permissions.

The **Score history** tab (`VIEW_SCORING_HISTORY`; judges, organisers and admins) lists every score of the competition, newest first: time, competitor, criterion, points out of the maximum, who recorded it, and badges: **Current** (the score that counts), **Corrected**, **Outside competition time**. Filter by competitor, criterion and time; **Show replaced** and **Show deleted** add those rows.

- **Reasons.** Add score, Correct, Delete, Delete all matching, Restore and Set points take an optional **Reason** (up to 500 characters). It is shown under the row (a delete's reason under the deleted row, with who deleted it), in **Score changes**, and in the audit log.
- **Output.** A score that came from a check run, or from Set points on one, keeps that run's standard output, standard error and run id. With `VIEW_SCORING_CHECKS` too, its **Output** button opens them below the row, as plain text. A correction shows the output of the score it replaced (`Based on score #<id>`); deleted rows keep theirs. Agent scores recorded before December 2026 may say `(standard error not stored)`.

- **Correct** (`EDIT_SCORING_HISTORY`; judges and admins) adds a correction with the new points. It keeps the original score time, so the chart's step stays in place, and the old row stays in the history, replaced. Correcting the same row twice answers `This score was corrected meanwhile. Reload and try again.`
- **Delete** removes one score and its corrections. **Delete all matching** removes all scores in the summary. Both actions require `DELETE_SCORING_RESULTS`. For **Delete all matching**, type the current competition name. If the filter changes, open the summary again.
- **Restore** is available under **Show deleted** until the purge. If deletion or restoration would make a score exceed the maximum, the server rejects the change.
- **Score changes** (linked from the tab) lists every correction, delete and restore: old and new points, who and when.
- The page hides **Add score** while **Publish Scores** is on. After publication, you cannot add, correct, delete or restore a score. If publication finishes first, the server refuses a pending change with HTTP 409. An archived competition cannot change.

## Automatic checks

If an organiser transfers a check to another agent, the server verifies the assignment before it accepts a pending report. A refused report from the previous agent changes neither the latest run nor the score.

A criterion can have an automatic check that a scoring agent runs for every competitor in rounds. A pass records the criterion's total points, a fail 0, and an error (the agent couldn't reach the machine) changes nothing. The **Checks** tab (`VIEW_SCORING_CHECKS`) shows each competitor's latest run per check; open a cell to see what the script printed on standard output and standard error. With `VIEW_SCORING_HISTORY` as well, each cell shows the **score that counts** (`10 / 20`, who recorded it on hover), and `agent: 20` in grey when the latest run measured something else (the criterion is held, or the scores are published or closed); `no score` means nothing is recorded yet. The opened run shows both: `Score: …, set by …` and `Latest run: …`.

- **Set points** (`RECORD_SCORING_RESULTS`) records your points, partial points too, and **holds** the criterion for that competitor: the agent's later outcomes are kept as runs but record nothing. Held cells are marked with who holds them. The box starts with the current score. The opened run stays on screen while the tab refreshes, and your score keeps its output. When a newer run arrives, the panel says so, **Set points** waits until you open it with **Show the newer run**, and if it arrived just as you saved you get `A newer run arrived for this check. Look at its output and set the points again.` (`409`).
- **Any score a person records** for a checked criterion holds it the same way: Add score, a personal-key score, a correction ([decision 0026](../../.ai/decisions/0026.accepted.a-persons-score-holds-a-checked-criterion.md)).
- **Release to agent** ends the hold and records the latest run's points at once, if they differ, with that run's output.
- Set points and Release work from the start until the organiser closes agent scoring, **also after the end time**, and not while the scores are published or the competition is archived (`409`).

## Checking points

Open the competition from the home page (`/competition/<id>`).

- **The chart** shows each competitor's total over time. Each line keeps its own colour and marker. Point to a legend entry to highlight the line. Select the entry to hide or show that line. When names repeat, use the competitor ID in parentheses to identify the correct line. The chart and the table each have a full-screen button for use with a projector.
- **The results table** ranks competitors by total, 20 per page (**Show all** lists everyone). Click **Criteria** on a row to see that competitor's current points for each criterion, out of the criterion's maximum (for example `7 / 10`). The button needs a login, and it appears for non-admins only once the organiser publishes scores. Open rows refresh with the chart. A row's total always equals the sum of its criteria, because both count the same scores. Admins, and others who can see unpublished results, also see who recorded each current score.

Admins see everything at any time; see [../admin/running-a-competition.md](../admin/running-a-competition.md#6-what-people-see-and-when).
