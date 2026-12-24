---
paths:
  - "app/backend/src/*/java/com/arbitaja/backend/competition/**"
---

# Competitions and competitors

See [competition administration](../../docs/admin/running-a-competition.md) and [deletion](../../docs/admin/deleting-things.md). Apply the shared access and deletion rules in `backend-hexagonal.md`.

## State and times

- Read current state under a competition row lock before changes to the competition, memberships, archive or deletion status. Use `FOR NO KEY UPDATE` for these writes and to close or reopen agent scoring. To link or unlink a criterion, lock the criterion first. See `backend-scoring.md` for score locks.
- Call `Competition.validateTimes()` in `ManageCompetitionService` on creation and update. Use it for each new save path. Require start and end, with end after start. Permit an empty `score_showtime` or a value from start through end. Return 400 `ValidationException` on failure. Use the same checks and messages in the admin form.
- Existing scores do not block time changes (spec 0027). `GetCompetitionService.getScoresOutsideTimes` serves `GET /v2/competition/{id}/scores-outside`. The `PUT` response also gives `scores_before_start` and `scores_after_end`. `CompetitionScoreTimesPort` calls `CompetitionScoreTimesPersistenceAdapter`. Use one native query on `scoring_history` without replaced rows. Include the start and end times in the range, as in `ScoringCompetition.isActiveAt`.

## Competitor links

Keep separate `personal_data` for each competitor and user. Link with `competitor.user_id` (spec 0034, `decisions/0035.*`). Apply all checks to new creation and link paths.

1. For creation with `user_id`, `linkToUser` and unlinking, `ManageCompetitorService` calls `CompetitorUserLinkGatewayPort`. `PamCompetitorUserLinkGatewayAdapter` calls PAM's `CompetitorUserLinkUseCase`. Exclude agent accounts from candidates and links. On refusal, use the returned reason string in the competition module's 403.
2. When you link the user, keep conflicting competitor data for published results, also in archived and deleted competitions (`CompetitorPersistenceAdapter.keepOwnDataInPublishedCompetitions`). When you remove the link, clear that data. Audit the two operations.
3. Reject changes to a linked competitor's name, email or school (409).

Check conflicts for links and for unlinked competitors with matching user email (`CompetitionScopePersistenceAdapter.COMPETES_IN`). Ignore case and surrounding spaces. Before user deletion, copy user data to linked competitors and then unlink them (`UserRepositoryPort.unlinkCompetitorsKeepingData`). See `backend-pam.md`.

## Archive and deletion

- `ManageCompetitionService` requires `ARCHIVE_COMPETITIONS`, published scores and a time after the end to archive (spec 0024). Use `Competition.assertNotArchived` and scoring's `ScoringCompetition`. Block changes to times, name, Publish Scores, competitors, criterion links, scores and linked criteria totals. Unarchive and restore require global keys.
- `DELETE /v2/competitor/{id}` rejects competitors with `scoring_history` or membership in a deleted competition (`EntityInUseException`, 409). If neither condition applies, remove the competitor, `competitor_competition` rows, check runs and holds. Do not remove scores.
- `DELETE /v2/schools/{id}` rejects schools with any `personal_data` row for a competitor, user or signup (409).
- `DELETE /v2/competition/{id}` requires global `MANAGE_COMPETITIONS`. Count deleted score rows as scores.
- Without scores, reject deletion for role assignments or active keys limited to the competition (409). Include standalone agent accounts. Exclude only the built-in agent's own assignment and keys from these checks. If deletion is possible, use only the purge ports below. Keep competitors and criteria. Remove the same related data as the purge, such as inactive keys and memberships (`decisions/0042.*`).
- With scores, require archive, the exact `competition_name` (409 on mismatch) and global `DELETE_SCORING_RESULTS`. Only mark the competition deleted (`decisions/0027.*`).
- Exclude `deleted_at` rows from all current and new ordinary lookups. This applies to public endpoints, persistence adapters, `ScoringCompetitionLookupPort` and PAM's `CompetitionScopePort`.

## Daily purge

`core/application/purge/PurgeDeletedDataService` runs at `app.deleted-data.purge-cron` without a transaction (spec 0041). Purge only data deleted more than `app.deleted-data.retention-days` days ago. Use `PurgeDeletedDataSteps` with `REQUIRES_NEW` and one `DELETED_DATA_PURGED` event for each competition. Recheck the cutoff under `FOR UPDATE` in the removal transaction.

On failure, log at ERROR. Keep that competition deleted and restorable. Continue with the others.

Use the gateways in `adapter/out/purge` in foreign-key order.

1. `ScoringDataPurgePort` removes scores, deleted scores, holds, runs, checks, agents, scripts, target hosts and criterion links.
2. `AccessDataPurgePort` removes role assignments, keys and agent accounts.
3. `CompetitionRepositoryPort.purge` removes the competition.

Finally remove unused competitors and criteria and old deleted score rows in one more transaction with its own event. Keep `PurgeDeletedDataService` outside these transactions.

## Public responses

- `CompetitionControllerV2` builds `CompetitionWebMapper.Viewer` from CheckAccess. Pass the viewer for every `CompetitionResponse`. Require `VIEW_COMPETITORS` for `full_name` and `alias`. Require `VIEW_USERS` for the organizer's `username`. Give everyone `display_name`. Use database views in competition and scoring (`database-model.md`).
- `GET /v2/competition/competitor/{competitorId}` lists that competitor's competitions, newest first. Return 404 for a missing competitor.
