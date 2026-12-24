---
paths:
  - "app/backend/src/*/java/com/arbitaja/backend/scoring/**"
---

# Scoring

Read `backend-competition.md` for competition state or membership changes. See [score requests](../../docs/app/add_history.md), [agents](../../docs/app/scoring-agents.md) and [judge actions](../../docs/judge/recording-points.md).

## Score entry

`POST /v2/scoring/history` takes `AddScoringHistoryRequest` and only a personal key (`backend-common.md`). The controller maps `ApiKeyAuthenticationToken` to `recordedByUserId`, `recordedByUsername` and `competitionLimit`. `RecordScoringHistoryService` applies these checks in order.

1. Reject a key for another competition or a user without `RECORD_SCORING_RESULTS` in this competition (403).
2. Check that the competition exists. Reject archive first (409 `Competition is archived`), then publication (409 `scoresPublished`, `decisions/0041.*`).
3. Require an existing linked criterion (`CompetitionScoringCriterionRepositoryPort.isLinked`, 404).
4. Require 0 ≤ points ≤ `totalPoints`. Reject negative points even without a total.
5. Require an existing enrolled competitor and an active competition at `Instant.now(clock)`.
6. Append a row with `added_by_user_id`. Return 201.

`RecordScoringHistoryService.recordScoreInApp` uses the same score rules through `ScoreRecordingRules`. In `core/application/history`, `ManageScoringHistoryService` appends corrections with `replaces_id` and the original score time. Reject another correction to a replaced row (409). See spec 0024 and `decisions/0024.*`.

- Delete one row with its chain or all filter matches. For bulk deletion, require matching `competition_name` and `expected_count`. Move rows to `scoring_history_deleted` with one native `DELETE … RETURNING` and `INSERT`. Support restoration.
- Use `ScoringCompetition` (`assertScoresCanChange`) for history changes. Reject changes during publication or archive. Audit each in-app change through `ScoringAuditPort` in the same transaction.
- For in-app additions, corrections, deletions and restorations, accept an optional reason (`Reason.of` trims it, maximum 500 characters). Store it on the row or change batch. Include it in the audit.
- Preserve agent stdout, stderr, `run_id` and start time (`ScoringHistoryEntry.withRunOutput`). A correction links to the previous row with `replaces_id`. Do not copy the output. For `GET …/history/{scoreId}/output`, start at the requested row. Follow the links through live and deleted rows to the nearest output in the competition (`ScoringHistoryTablePersistenceAdapter.findOutput`). Users must have `VIEW_SCORING_HISTORY` and `VIEW_SCORING_CHECKS`.

## Criteria and dashboard

- `PUT /v2/scoring/criteria/{id}` rejects `total_points` below the highest score that can count (409). Include current, older and restorable scores across competitions (`findHighestRecoverableScore`, `decisions/0043.*`). Reject a change to manual while checks use the criterion (409 `manualWithChecks`).
- `DELETE /v2/scoring/criteria/{id}` rejects criteria with history or checks (409). If the criterion has no history or checks, remove its competition links and the criterion.
- For current scores, exclude replaced rows (`NOT EXISTS (… r.replaces_id = sh.id)`). Apply this to all three dashboard queries and the history table's "current" mark. Count each row for dependency checks.
- For each competitor and criterion, use only the latest unreplaced row. Do not sum successive scores. For running totals, join `competition_scoring_criteria` as in the criterion table (spec 0017). Permit removal of a link to a scored criterion. Keep its rows. When you restore the link, count these rows again.
- Use one score query for each dashboard read with record projections in `ScoringHistoryJpaRepository`. The port method `findHistoryForCompetition` calls `findRunningTotalsForCompetition`. The other queries use `findLatestPerCompetitorAndCriterion` and `findLatestPerCriterionForCompetitor`. Keep index `add-scoring-history-dashboard-index`. Avoid N+1 queries.
- Use `GetScoringDashboardService.cutoffFor` for all current and new reads (spec 0026). Apply `created_at <= :cutoff` to the two latest-score queries. The chart's final total must equal the Criteria sum.
- Before publication, viewers without competition `VIEW_UNPUBLISHED_RESULTS` get `score_showtime` or `end_time` if null. Check with CheckAccess. For everyone else, use `endOfScoring`. Without checks, use `end_time`. With checks, use a time far in the future while agent scoring is open. After closure use the later of `end_time` and closure (`decisions/0028.*`).
- `GET .../competition/{id}/history` is public, without a permission annotation. Use the same cutoff. Read the SQL and Java logic before changes. SQL calculates running totals. Java groups the rows by competitor in one pass. Keep the floating-point correction.
- Require `VIEW_SCORING_RESULTS` for `GET .../criteria` and `.../criteria/competitor/{id}`. Before `publish_scores`, `assertViewerCanSeeScores` also requires `VIEW_UNPUBLISHED_RESULTS` (403). Join `added_by_user_id` in the two latest-score queries. Set `recorded_by` to the username only with `VIEW_UNPUBLISHED_RESULTS`. Without this permission, return `null`.
- Use `competition_competitor_person.display_name` in competitions and `display_name` from `competitor_person` elsewhere (`database-model.md`). `ScoringCompetitor.resolvedDisplayName` returns the view value. Names can repeat. Include `competitor_id` (`decisions/0007.*`).

## Checks and agents

In `core/application/check` and `core/application/agent`, audit each change. Reject changes during archive (spec 0023). The frontend uses scopable `ACCESS_COMPETITION_ADMIN` for setup (`decisions/0031.*`). No backend endpoint checks this key. Each requires its own permission.

- `ManageScoringChecksService` manages target hosts, scripts with SHA-256, checks and competitor variables. Allow only one check for each criterion. Exclude `is_manual` criteria. Compile `regex` and `wildcard` as RE2 with `com.google.re2j`.
- `ManageScoringAgentsService` registers, edits, renames, renews keys, sets defaults and deletes agents. Rename the account too (`AgentAccountPort.rename`). Replace `competitor_ids` on registration and change. The first manual registration sets the default unless the user selected the built-in agent first (see the implementation note in `decisions/0038.*`). Other standalone agents prevent default deletion.
- `GetAgentAssignmentService` fills placeholders for each competitor with pure `Placeholders` and `CheckTargets`. Omit targets with missing substitutions. A `local` check can omit the target host. An `ssh` check requires one.
- `AgentRequests.authorize` checks each agent call. Require an enabled agent in the key's competition, an allowed address and `RECORD_SCORING_RESULTS`.
- Use only `ScoringCheck.runBy` for assignments and outcomes (`decisions/0032.*`). `AgentMode` selects the named agent (`AGENT`) or `AgentRequests.defaultAgentOf` with `is_default` (`COMPETITION_DEFAULT`). For `COMPETITOR_DEFAULT`, use `competitor_competition.agent_id` if present. If absent, use the competition default.
- `ReportCheckOutcomesService` accepts or rejects each outcome separately. Keep the latest run for each check and competitor pair. Record a score only when the points change. During a hold or publication, keep the run without a score.
- `HoldScoreService` handles Set points and Release. For Set points with `run_id`, reject a stale run (409). Copy the selected run's output to the score. `GetCheckRunsService` gives current recorded scores only with `VIEW_SCORING_HISTORY`.
- `CloseAgentScoringService` controls closure and reopening. `ScoringCompetition.isAgentScoringOpenAt` is true from the start until closure. `agentScoresRecordAt` also excludes publication and archive. For personal keys and Add score, `isActiveAt` includes the start and end times. Set points and Release use the agent window. Publication also blocks their scores (`decisions/0028.*`, `decisions/0041.*`).

## Locks and shared helpers

Use these helpers for new paths too (specs 0032 and 0040).

- For human scores, call `ScoreLockPort.lock(competition, competitor, criterion)` before you read the maximum or hold. `ScoreLockPersistenceAdapter` uses transaction-scoped PostgreSQL advisory locks. Take one key for each human score operation. Do not take multiple keys individually.
- In `ReportCheckOutcomesService`, authorize the agent before locks. Use initial check and criterion IDs only to select locks. Before you read holds or current scores, lock each named competitor and criterion pair. Use `ScoreLockPort.lockAll` in one statement with sorted keys to prevent deadlock.
- For score changes, take score or history row locks first. Then call `ScoreRecordingRules.competitionForScoring` in the transaction. Read current state under `FOR SHARE`. Do not reuse the initial authorization result for this check (decisions 0024, 0028, 0041).
- For reports, `AgentRequests.lockAssignment` calls `competitionForScoring` after the score locks. Reread the agent, defaults, memberships and checks under the competition lock. Do not score a check without a lock in this batch.
- Load the data once for each batch. Include checks, memberships with agents, checkable criteria, stored run IDs and start times, open holds and current scores. Update this data as the batch writes. Keep the read count fixed. Do not run a query for each outcome.
- Share a criterion lock in score transactions. Before you examine scores for a criterion change, get an exclusive lock (`decisions/0043.*`).
- Use `ScoreRecordingRules.competitionForRoutingChange` before changes to agents, defaults or agent selection for checks or competitors. It takes `FOR NO KEY UPDATE` on the competition. Use `changeableCompetition` for other setup changes. Each method checks that the competition exists and is not archived.
- Use `personScore` to check links, points and enrollment and build human scores in `RecordScoringHistoryService` and `HoldScoreService`. Each human score on a checked criterion opens or keeps a hold through `PersonScoreHolds` or `HoldScoreService` (`decisions/0026.*`). Record `SCORE_HELD` only if `holdIfNotHeld` inserts a row.
- Use `ScoringUsers.idOf` for the session user ID, `ScoringAuditDetails.ofScore` for audit names and `check/UniqueNames.assertFree` for host, script and agent names.
- Use only `ScoringCompetition.agentScoringRefusal` for competition time and state restrictions on agent scores. Return its message in reports. Set points and Release throw through `assertAgentScoringOpen`.

## Server Built-in Agent

Use `core/application/builtin` (spec 0042, `decisions/0037.*`, `decisions/0038.*`). Without `app.builtin-agent.enabled` (`BuiltinAgentProperties`), return 404 `builtinAgentOff` and create nothing.

- `BuiltinAgentMaintenance` provides an agent for each competition outside archive and deletion lists. `ManageCompetitionService.createCompetition` calls `ensureFor` through the competition gateway. `AgentAccountPort.createBuiltinAccount` skips escalation because no person acts. Renew keys before expiry.
- Write all agent files through `BuiltinAgentFilesPort` only after commit (`reconcileAfterCommit`). Reconcile on startup and each `app.builtin-agent.reconcile-interval`. Include host changes and deletions. The configuration identifies host logins by name.
- Do not select the built-in agent automatically. Reserve `builtin`. Reject deletion, rename, manual key renewal and allowed addresses (409).
- `BuiltinAgentService` sends SSH keys and passwords directly from requests to files (`SecretKind`, generated names). Do not put secrets in databases, logs, audits or responses. Store only the generated filename, fingerprint (`SshPrivateKey.fingerprint`), author and time as secret metadata. Override `toString` in secret records.
- Match `EffectiveLogin` to the agent's `config.ForCompetition`. Host login overrides competition default, which overrides server default. Server logins require `use_server_logins`. Only `MANAGE_BUILTIN_AGENT` can set it.
- Match `forget/<id>` to `forget-applied-<id>` by host, fingerprint and request time. Hide only pending keys. Delete only matching rows (`BuiltinAgentMaintenance.acknowledged`). Block changes during archive (`ScoreRecordingRules.changeableCompetition`).
