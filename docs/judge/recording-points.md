# Recording and checking points

Audience: judges · Describes: `ScoringHistoryControllerV2`, `ScoringDashboardControllerV2`, `app/frontend/src/views/competitionViews/competitionShow.vue`, `components/generic/competitions/competitionResultTabel.vue` · Checked against code: 2026-12-06

## Recording points

Arbitaja has **no screen for entering points yet**. Points reach the system in one of two ways, both through the scoring API with the server's API key:

- **Automatically.** A check script (often Ansible) inspects the competitor's work and sends the score.
- **By hand.** A judge or an organiser sends the score with `curl` or a small script.

Both are described in [../app/add_history.md](../app/add_history.md). Ask the organiser for the API key and for the competition, competitor and criterion IDs.

Things to know:

- **Send the full score, not a difference.** The latest value sent for a competitor and criterion **replaces** the previous one. To award 7 out of 10 after an earlier 5, send `7`, not `2`.
- **Corrections.** Send the correct value. Earlier values stay in the history, which is what the score-over-time chart shows, but they no longer count.
- **Only while the competition runs.** Scores are accepted only between its start and end time.
- **Limits.** Points can't exceed the criterion's total points.

## Checking points

Open the competition from the home page (`/competition/<id>`).

- **The chart** shows each competitor's total over time.
- **The results table** ranks competitors by total. Click **Criteria** on a row to see that competitor's current points for each criterion, out of the criterion's maximum (for example `7 / 10`). The button needs a login, and it appears for non-admins only once the organiser publishes scores. Open rows refresh with the chart.

Admins see everything at any time; see [../admin/running-a-competition.md](../admin/running-a-competition.md#6-what-people-see-and-when).
