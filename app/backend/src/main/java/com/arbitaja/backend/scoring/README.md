# Scoring (Hexagonal)

Scoring criteria, score recording (scoring history) and the results dashboard, built in the
same hexagonal style as PAM and Competition.

`POST /v2/scoring/history` is a public contract for external scripts, documented in `docs/app/add_history.md`. Who sees which results and when is in `docs/admin/running-a-competition.md`.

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

## Endpoints

### Scoring criteria — `/v2/scoring/criteria`

- `GET /v2/scoring/criteria`
- `GET /v2/scoring/criteria/{id}`
- `GET /v2/scoring/criteria/by-competition/{competitionId}`
- `POST /v2/scoring/criteria`
- `PUT /v2/scoring/criteria/{id}`: returns **409** if the new `total_points` is below a score already recorded for the criterion.
- `DELETE /v2/scoring/criteria/{id}`: also removes its competition links. Returns **409** if any scores have been recorded for the criterion.
- `POST /v2/scoring/criteria/{criterionId}/competitions/{competitionId}`
- `DELETE /v2/scoring/criteria/{criterionId}/competitions/{competitionId}`

### Recording results — `/v2/scoring/history`

- `POST /v2/scoring/history`: JSON body `{competition_id, competitor_id, criteria_id, points}`.
  Needs a personal API key in `X-API-KEY` (not a session); the score is recorded as the key's
  user (`added_by_user_id`), who needs `RECORD_SCORING_RESULTS`. The criterion must be linked to the
  competition (404 otherwise), and points can't be negative. See `docs/app/add_history.md`.

### Dashboard — `/v2/scoring/dashboard`

- `GET /v2/scoring/dashboard/competition/{competitionId}/history`: running totals count only criteria linked to the competition, so they match the `criteria` endpoints.
- `GET /v2/scoring/dashboard/competition/{competitionId}/criteria`
- `GET /v2/scoring/dashboard/competition/{competitionId}/criteria/competitor/{competitorId}`

Both `criteria` endpoints list each criterion as `criterion_id`, `criterion_name`, `points` (the latest score, 0 if none) and `total_points` (the criterion's maximum, absent if it has none).

## Performance notes

The dashboard read paths avoid an N+1 traversal by using three single-query
operations on `ScoringHistoryJpaRepository`:

- `findHistoryForCompetition` — one query for the running-total chart, ordered for a
  linear-time client-side aggregation.
- `findLatestPerCompetitorAndCriterion` — one query for the per-criterion result grid.
- `findLatestPerCriterionForCompetitor` — same idea scoped to a single competitor.

All three take the same viewer cutoff from `GetScoringDashboardService.cutoffFor`, so the
chart and the per-criterion results always count the same scores (spec 0026).
