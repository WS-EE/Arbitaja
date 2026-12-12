# Running a competition

Audience: admins · Describes: `app/frontend/src/components/admin/**`, `CompetitionControllerV2`, `ScoringCriterionControllerV2`, `ScoringDashboardControllerV2`, `GetScoringDashboardService`, `ScoringCompetition.isActiveAt`, `Competition.validateTimes`, `addEditCompetition.vue` (the organiser option), `components/generic/competitions/competitionShow.vue`, `competitionChartResults.vue` · Checked against code: 2026-12-12

This page takes a competition from nothing to published results. Every step uses the admin panel: log in, then choose **Admin** in the top bar. The admin panel requires the `ADMIN` permission key; the individual actions need the keys listed in [users-roles-permissions.md](users-roles-permissions.md).

## 1. Schools

Choose **Admin → Schools** and add every school that competitors and users belong to. Competitors and users pick their school from this list.

## 2. Competitors

Competitors are added from a competition's **Edit Competitors** page (step 4). Each competitor has:

- a full name, email and school. These can be corrected later on the **Edit Competitors** page, even after scores were recorded.
- if the competitor is also a user (a judge, scorer or admin taking part), a **link** to that user. Use the user's email: the app refuses a user's email on an unlinked competitor and offers to link instead. Linking needs `ASSIGN_ROLES`; once linked, the [conflict-of-interest rule](users-roles-permissions.md#roles-in-one-competition) keeps that person from recording or seeing unpublished results in their own competition.
- a **public display name type**, which decides what the public sees on the results and on the competition pages: the full name (`1`), the school name (`2`) or an alias (`3`). Only people with `VIEW_COMPETITORS` see a competitor's full name and alias regardless of this setting.

Display names are not unique. Two competitors from the same school, shown by school name, look identical on the chart, but the app keeps them apart by their id.

## 3. Scoring criteria

Choose **Admin → Criteria** and create the criteria. The ones that matter here:

- **name** and **description**: shown in results
- **total points**: the maximum score for the criterion. Recording more than this, or a negative score, is refused. You can't lower it below a score already recorded for the criterion in any competition (409 names the competition).

The same criterion can be linked to several competitions.

## 4. The competition

Choose **Admin → Competitions → new** and fill in:

| Field | Meaning |
| :--- | :--- |
| Name | shown everywhere |
| Start Time, End Time | the competition is **running** from start to end, both included. Points can only be recorded while it is running. Both are required, and the end must be after the start. |
| Public Score Update Time (`score_showtime`) | the public score chart stops updating at this time, until the scores are published. Admins keep seeing updates until the end time. Typically this is set a little before the end, so the final standings stay hidden until the ceremony. It must be between the start and the end time (equal to the end means nothing is hidden). The form requires it; through the API it may be left empty, and the public chart then runs to the end time. |

The server checks these times on every save, also when an organiser edits a competition through the API, and refuses bad ones with `400` ([../troubleshooting.md](../troubleshooting.md)). A competition saved with bad times before this check keeps working until someone saves it again.
| Publish Scores (`publish_scores`) | when on, logged-in users can see the per-criterion results, and everyone's chart runs to the end time: publishing lifts the show-time freeze. Turn it on after the ceremony. Admins can always see everything. |
| Organizer | the user responsible for the competition, shown as its contact. The name alone grants no rights. Tick **Make this person the organiser** (shown with `ASSIGN_ROLES`) to also give them the `organiser` role in this competition when you save. |

Save the competition, then:

- **Edit Competitors:** add the competitors who take part, or create new ones here.
- **Edit Criteria:** link the criteria for this competition. Scores are accepted only for linked criteria, and only linked criteria count towards the totals.

Removing a competitor or criterion **from a competition** only removes the link. The competitor or criterion itself remains, and so do any scores already recorded.

**Judges and organisers.** Give people rights in this competition only, on their edit page under **Roles** (pick `judge` or `organiser` and the competition, **Add**, **Save Roles**):

- a `judge` records points and sees unpublished results in this competition only
- an `organiser` also edits the competition and its competitors

Someone who competes in the competition can't be given either role there, and never sees its unpublished results or records points in it, even with a global role. Details are in [users-roles-permissions.md](users-roles-permissions.md#roles-in-one-competition).

## 5. During the competition

Points are recorded as **scoring history**. Each record holds the points for one competitor on one criterion at one moment. A criterion's current score is the **latest** record, not a sum, so recording a new value for the same competitor and criterion replaces the old one.

There is no screen for entering points yet. They are sent to `POST /api/v2/scoring/history` with a personal API key, from automation or by hand with curl. Give judges the `judge` role in the competition (or the global `scorer` role) so they can create their own keys, limited to that competition; for check scripts, create a script account (see [users-roles-permissions.md](users-roles-permissions.md)). Each score records who sent it, and the **Criteria** rows show it to admins; see [../app/add_history.md](../app/add_history.md) and [../judge/recording-points.md](../judge/recording-points.md).

## 6. What people see, and when

The competition page (`/competition/<id>`) shows a score-over-time chart and a results table ranked by total. For those allowed, each row of the table has a **Criteria** button that opens the competitor's current points per criterion.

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
| Not logged in | yes, up to `score_showtime` (or the end time if no show time is set); up to the end time once `publish_scores` is on | no |
| Logged in, without `VIEW_UNPUBLISHED_RESULTS` | the same as not logged in | only once `publish_scores` is on, and only with `VIEW_SCORING_RESULTS` (the default `user` role has it) |
| Logged in with `VIEW_UNPUBLISHED_RESULTS` (the `admin` role has it) | yes, up to the end time | always, with `VIEW_SCORING_RESULTS` |

The chart, the results table's totals and the per-criterion results always count the same scores for the same viewer, so a row's total equals the sum of its criteria. Until `publish_scores` is on, the public sees the chart frozen at `score_showtime` and no per-criterion results; once it is on, everyone sees the final results everywhere.

### Showing results at the venue

To show the results on a projector or a large screen, open the competition page and click the full-screen button (⛶) on the chart or on the results table. That part then fills the screen with larger text. The auto-refresh controls are hidden in full screen, but refreshing keeps going with the settings chosen before, so set **Auto refresh** first. Press Esc, or the button again, to leave full screen.

Each competitor's line has its own colour, marker shape and, past ten competitors, dash style, so lines stay apart with up to 20 competitors, and the colours stay the same when the chart refreshes. Hover over a name in the legend to highlight that competitor's line.

## 7. After the competition

- Turn on **Publish Scores** when results may be shown.
- A competition with recorded scores **cannot be deleted**, and neither can its competitors or criteria. This protects the results; see [deleting-things.md](deleting-things.md).
