# Recording and checking points

Audience: judges · Describes: `ScoringHistoryControllerV2`, `ScoringDashboardControllerV2`, `app/frontend/src/components/generic/competitions/competitionShow.vue`, `competitionChartResults.vue`, `components/generic/competitions/competitionResultTabel.vue`, `competitorCriteriaResults.vue`, `components/generic/apiKeys/apiKeysCard.vue` · Checked against code: 2026-12-12

## Recording points

Arbitaja has **no screen for entering points yet**. Points reach the system in one of two ways, both through the scoring API with a personal API key:

- **Automatically.** A check script (often Ansible) inspects the competitor's work and sends the score.
- **By hand.** A judge or an organiser sends the score with `curl` or a small script.

Both are described in [../app/add_history.md](../app/add_history.md). Create your own key on your profile page (**API keys**); you need the global `scorer` role, or the `judge` role in a competition. A judge must limit the key to their competition. Scores you send with it are recorded as yours. For a check script, the organiser can set up a script account with its own key. Ask the organiser for the competition, competitor and criterion IDs.

Things to know:

- **Send the full score, not a difference.** The latest value sent for a competitor and criterion **replaces** the previous one. To award 7 out of 10 after an earlier 5, send `7`, not `2`.
- **Corrections.** Send the correct value. Earlier values stay in the history, which is what the score-over-time chart shows, but they no longer count.
- **Only while the competition runs.** Scores are accepted only between its start and end time.
- **Limits.** Points can't exceed the criterion's total points.

## Checking points

Open the competition from the home page (`/competition/<id>`).

- **The chart** shows each competitor's total over time. Each competitor's line keeps its own colour and marker, and hovering over a name in the legend highlights that line. The chart and the table each have a full-screen button for showing them on a projector.
- **The results table** ranks competitors by total. Click **Criteria** on a row to see that competitor's current points for each criterion, out of the criterion's maximum (for example `7 / 10`). The button needs a login, and it appears for non-admins only once the organiser publishes scores. Open rows refresh with the chart. A row's total always equals the sum of its criteria, because both count the same scores. Admins, and others who can see unpublished results, also see who recorded each current score.

Admins see everything at any time; see [../admin/running-a-competition.md](../admin/running-a-competition.md#6-what-people-see-and-when).
