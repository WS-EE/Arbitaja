# Scoring (Hexagonal)

Scoring criteria, score recording (scoring history, corrections, deletes), the results dashboard,
and checks with scoring agents (spec 0023), built in the same hexagonal style as PAM and Competition.

`POST /v2/scoring/history` is a public contract for external scripts, documented in `docs/app/add_history.md`; the agent API (`/v2/scoring/agent/…`) is one for scoring agents, documented in `docs/app/scoring-agents.md`. Who sees which results and when is in `docs/admin/running-a-competition.md`.

## Structure

- `adapter/in/web` - REST controllers, request/response DTOs, AOP guard, exception handler.
  `POST /v2/scoring/history` is authenticated by a personal API key in `common/security`
  (`ApiKeyAuthenticationFilter`, keys belong to PAM); the controller reads the key's user from
  the `ApiKeyAuthenticationToken`
- `core/port/in` - use-case interfaces (criterion, history, dashboard, security)
- `core/application` - use-case implementations
- `core/domain` - domain models and domain exceptions
- `core/port/out` - output ports (criterion, history, lookup, security)
- `adapter/out/persistence` - JPA persistence adapters (with their own slim entities for
  competition/competitor lookups so the module is decoupled from other aggregates)
- `adapter/out/security` - delegates permission checks to PAM
- `adapter/out/files` - writes the Server Built-in Agent's keys, configuration and secrets (spec 0042)
- `adapter/in/scheduling` - the built-in agent's reconcile job

## Endpoints

### Scoring criteria — `/v2/scoring/criteria`

- `GET /v2/scoring/criteria`
- `GET /v2/scoring/criteria/{id}`
- `GET /v2/scoring/criteria/by-competition/{competitionId}`
- `POST /v2/scoring/criteria`
- `PUT /v2/scoring/criteria/{id}`: returns **409** if the new `total_points` is below any score that can count for the criterion. This includes earlier scores and deleted scores until the purge. A correction excludes the row that it replaces.
- `DELETE /v2/scoring/criteria/{id}`: also removes its competition links. Returns **409** if any scores have been recorded for the criterion, or a check tests it.
- `POST /v2/scoring/criteria/{criterionId}/competitions/{competitionId}`
- `DELETE /v2/scoring/criteria/{criterionId}/competitions/{competitionId}`

### Recording results — `/v2/scoring/history`

- `POST /v2/scoring/history`: JSON body `{competition_id, competitor_id, criteria_id, points}`.
  Needs a personal API key in `X-API-KEY` (not a session); the score is recorded as the key's
  user (`added_by_user_id`), who needs `RECORD_SCORING_RESULTS`. The criterion must be linked to the
  competition (404 otherwise), and points can't be negative. See `docs/app/add_history.md`.

### Score history — `/v2/scoring/history/competition/{competitionId}` (spec 0024)

- `GET` (paged, filters) and `GET /filters`: `VIEW_SCORING_HISTORY`
- `POST`: **Add score** in the app, `RECORD_SCORING_RESULTS`
- `POST /{scoreId}/corrections`: `EDIT_SCORING_HISTORY`; 409 when the row is already replaced
- `DELETE /{scoreId}`, `GET /summary`, `DELETE` (by filter, with `expected_count` and the exact `competition_name`), `POST /restore`: `DELETE_SCORING_RESULTS`
- `GET /changes`: the Score changes view of deletes and restores, `VIEW_SCORING_HISTORY`
- `GET /{scoreId}/output`: the check output kept with an agent's score or its corrections, `VIEW_SCORING_HISTORY` and `VIEW_SCORING_CHECKS` (spec 0035)

Adds, corrections, deletes (`reason` query parameter) and restores take an optional `reason`, at most 500 characters. Every change is refused while the scores are published or the competition is archived, and is audited.

### Checks and agents — `/v2/scoring/competition/{competitionId}` (spec 0023)

- `target-hosts`, `scripts`, `checks`, `competitor-variables`: `GET` with `VIEW_SCORING_CHECKS`, changes with `MANAGE_SCORING_CHECKS`
- `agents`, `agents/{id}/key`, `agents/{id}/default` (`PUT`, spec 0030), `competitor-agents/{competitorId}` (`PUT` only), `agent-scoring/close`, `agent-scoring/reopen`: `GET` with `VIEW_SCORING_CHECKS`, changes with `MANAGE_SCORING_AGENTS`
- `check-runs`: `VIEW_SCORING_CHECKS`; its `scores` (the recorded current scores) are filled only with `VIEW_SCORING_HISTORY`
- `competitor/{competitorId}/criteria/{criterionId}/hold`: `PUT` (Set points; with `run_id`, 409 when a newer run arrived) and `DELETE` (Release), `RECORD_SCORING_RESULTS`

### Server Built-in Agent (spec 0042; 404 while `BUILTIN_AGENT_ENABLED` is off)

- `/v2/scoring/builtin-agent`: `GET`, `PUT`; `secret` (`PUT`, `DELETE` with `jump` and `kind`); `competitions/{competitionId}` (`PUT`, `use_server_logins`): `MANAGE_BUILTIN_AGENT`
- `/v2/scoring/competition/{competitionId}/builtin-agent/`: `logins` (`GET`, `PUT`), `secret` (`PUT`, `DELETE` with `host_id`, `jump` and `kind`), `host-keys` (`GET`, `POST`, `DELETE` with `host_name` and `fingerprint`): `MANAGE_SCORING_AGENTS`; changes give 409 while the competition is archived

Keys and passwords are write-only: responses carry only their fingerprint and who set them when. See `docs/app/scoring-agents.md`.

### Agent API — `/v2/scoring/agent` (agent keys only)

- `GET /assignment` (ETag, `If-None-Match`) and `POST /outcomes`; every call goes through `AgentRequests.authorize`. See `docs/app/scoring-agents.md`.

### Dashboard — `/v2/scoring/dashboard`

- `GET /v2/scoring/dashboard/competition/{competitionId}/history`: running totals count only criteria linked to the competition, so they match the `criteria` endpoints.
- `GET /v2/scoring/dashboard/competition/{competitionId}/criteria`
- `GET /v2/scoring/dashboard/competition/{competitionId}/criteria/competitor/{competitorId}`

Both `criteria` endpoints use the competition’s saved display name when one exists. They list each criterion as `criterion_id`, `criterion_name`, `points` (the latest score, 0 if none) and `total_points` (the criterion's maximum, absent if it has none).

## Performance notes

The dashboard read paths avoid an N+1 traversal by using three single-query
operations on `ScoringHistoryJpaRepository`:

- `findHistoryForCompetition` — one query for the running-total chart, ordered for a
  linear-time client-side aggregation.
- `findLatestPerCompetitorAndCriterion` — one query for the per-criterion result grid.
- `findLatestPerCriterionForCompetitor` — same idea scoped to a single competitor.

All three take the same viewer cutoff from `GetScoringDashboardService.cutoffFor`, so the
chart and the per-criterion results always count the same scores (spec 0026).
