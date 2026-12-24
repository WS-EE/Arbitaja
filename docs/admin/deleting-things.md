# Deleting things

Audience: admins; developers changing deletes · Describes: the `EntityInUseException` classes in `pam`, `competition` and `scoring` (`core/domain/exception/`), `ManageCompetitionService` (with `CompetitionRepositoryPort`'s role-assignment and API-key counts), `ManageSchoolService`, `ManageCompetitorService`, `ManageScoringCriterionService`, `CreateRoleService` (with `RoleHierarchyRepositoryPort.findSeniors` and `SodConstraintRepositoryPort.findNamesContainingRole`), `UpdateUserService`, `ManageScoringChecksService`, `ManageScoringAgentsService`, `ManageScoringHistoryService`, `BuiltinAgentService`, `PurgeDeletedDataService`, `common/web/DataIntegrityMessages` · Checked against code: 2026-12-24

Arbitaja **refuses** a delete that would remove recorded scores along with something else, or leave other records pointing at nothing. Nothing is deleted along with it. The app shows a message that says what is in the way, and the API answers `409 Conflict` with that message:

```json
{"error": "Domain error", "message": "School 'Tallinn Polytechnic' is used by 3 people (competitors, users or signups) and cannot be deleted. Move them to another school first."}
```

The reason for refusing: scores are the record of a competition and can't be recreated, so a mistaken click must not destroy them. Scores are deleted only on purpose, through their own steps: [Deleting scores and competitions](#deleting-scores-and-competitions) below. **Deleted scores count as recorded scores** in every refusal below until the purge removes them, because a restore puts them back with their competitor, criterion, competition and recording user. See `.ai/decisions/0024.*`, `.ai/decisions/0027.*` and `.ai/decisions/0010.*`.

## What is refused, and what to do

| Deleting | Refused when | Message | What to do |
| :--- | :--- | :--- | :--- |
| Competition | scores have been recorded in it, and it isn't archived | `Competition '<name>' has recorded scores. Archive it first.` | Archive it (after its end, with published scores), then delete it: see below. |
| Competition without scores | users other than the Server Built-in Agent hold a role in it (judge, organiser) | `Competition '<name>' has <n> role assignments (such as judges or organisers). Remove them on the users' pages before deleting the competition.` | Remove those competition roles on each user's edit page. |
| Competition without scores | API keys limited to it still work, except the Server Built-in Agent's key | `Competition '<name>' has <n> active API keys limited to it. Revoke them before deleting the competition.` | Revoke them under **Admin → Access → API keys**. |
| Competition | it is archived, the delete would be a change | `Competition '<name>' is archived. Unarchive it before changing it.` | Changing an archived competition (times, competitors, criteria links) needs Unarchive first. Deleting it is allowed. |
| Competitor | scores have been recorded for them | `Competitor <id> has recorded scores and cannot be deleted` | Keep them, or remove them only from the competition (see below). |
| Competitor | they are in a deleted competition | `Competitor <id> is in the deleted competition '<name>' and cannot be deleted until it is purged on <date>.` | Wait for the purge, which removes them if nothing else uses them. |
| Scoring criterion | scores have been recorded for it | `Scoring criterion '<name>' has recorded scores and cannot be deleted` | Keep it, or unlink it from competitions you are still setting up. |
| Scoring criterion | a scoring check tests it | `Scoring criterion '<name>' is tested by <n> scoring check(s). Delete them in the competitions' check setup first.` | Delete the check first. |
| Scoring criterion | an archived or deleted competition links it | `Competition '<name>' is archived. …` or `Scoring criterion '<name>' is used by the deleted competition '<name>' and cannot be changed this way until it is purged on <date>.` | Unarchive the competition, or wait for the purge. |
| Target host | checks use it | `Target host '<name>' is used by <n> check(s). Change or delete them first.` | Point those checks at another host, or delete them. |
| Target host | recorded scores name it | `Target host '<name>' cannot be deleted because recorded scores refer to it` | Keep it. |
| Script | checks use it | `Script '<name>' is used by <n> check(s). Change or delete them first.` | Give those checks another script, or delete them. |
| Check | it recorded scores | `The check of criterion '<name>' recorded scores and cannot be deleted. Change it instead.` | Change its script, host or rule instead. |
| Scoring agent | it is the competition's default agent and other agents that aren't built-in exist | `Scoring agent '<name>' is the competition's default agent. Make another agent the default first.` | **Make default** on another agent first. |
| Scoring agent | checks name it (the only agent also counts the checks that run on the default or a competitor's agent) | `Scoring agent '<name>' runs <n> check(s). Give them another agent or delete them first.` | Give the checks another agent, or delete them. |
| Scoring agent | it is a competitor's own agent | `Scoring agent '<name>' is the default agent of <n> competitor(s). Give them another agent first.` | **Edit** the agent and untick those competitors, or tick them on another agent. |
| Scoring agent | it recorded scores | `Scoring agent '<name>' recorded scores and cannot be deleted. Disable it instead.` | Disable it: that stops its key at once. |
| Scoring agent | it is the Server Built-in Agent (spec 0042) | `The Server Built-in Agent can't be deleted: disable it instead.` | **Edit** it and untick **Enabled**: it then runs nothing in this competition. |
| Anything of a competition's checks and agents | the competition is archived | `Competition '<name>' is archived. Unarchive it before changing it.` | Unarchive first. |
| School | any competitor, user or pending signup belongs to it | `School '<name>' is used by <n> people (competitors, users or signups) and cannot be deleted. Move them to another school first.` | Change those people's school, or decline the signups, then delete. |
| A system role (`user`, `admin`, `scorer`) | always | `Role '<name>' is a system role and cannot be deleted` | It can't be deleted. Change its permissions instead. Renaming it is refused too: `Role '<name>' is a system role and cannot be renamed`. |
| Any other role | it is in a separation-of-duties set | `Role '<name>' is in separation-of-duties sets <sets>. Remove it from them before deleting the role.` | Edit those sets under **Admin → Access → Separation of duties**. |
| Any other role | another role inherits it | `Role '<name>' is inherited by <roles>. Remove it from their inherited roles before deleting it.` | On those roles' edit pages, untick it under **Inherits**. |
| Any other role | it is assigned to users | `Role '<name>' is assigned to <n> users. Remove it from them before deleting the role.` | Remove the role from those users first. |
| User | they are the organizer of a competition | `User '<username>' is the organizer of <competitions>. Choose another organizer for those competitions before deleting the user.` | Edit those competitions and choose another organizer. |
| User | they organised a deleted competition that the purge hasn't removed yet | `User '<username>' is the organizer of the deleted competition '<name>'. It is removed by the purge on <date>, or restore it and choose another organizer.` | Wait for the purge on that date, or restore the competition (**Admin → Competitions → All competitions → Deleted**), choose another organizer, and delete it again. |
| User | they are a scoring agent's account (`agent-<competition>-<name>`) | `User '<username>' is the account of scoring agent '<name>' in competition '<competition>'. Delete the agent on the competition admin page instead.` | Delete the agent on the competition admin page (**Agents** tab): that deletes its account and keys. Renaming the account on the Users page is refused the same way (`… Rename the agent instead.`). |
| User | they have recorded scores | `User '<username>' has recorded scores and cannot be deleted` | Keep the account, and remove its roles if it should lose access. Revoking its API keys, or turning off its password login, also stops it. |
| User | they are the last user who can both assign and manage roles | `This change would leave no user who can both assign roles and manage roles (ASSIGN_ROLES and MANAGE_ROLES). …` | Give another user those permissions first. |

## What a delete removes when it is allowed

- **Competition without scores:** what the purge removes with a competition, except the competitors and criteria themselves: its competitor and criterion links, the revoked or expired API keys limited to it, its check setup (check runs, checks, scripts, target hosts) and its holds, such as one a judge's score left after the score was deleted and purged. An agent still registered blocks it through its account's role assignment: delete the agent first. The Server Built-in Agent doesn't block it: its account, key, logins and host keys go with the competition, and its key file is removed.
- **Competitor:** their competition links, their check runs and holds.
- **Scoring agent:** its script account (with its role assignment) and its keys.
- **Target host:** the Server Built-in Agent's logins for it, with their key and password files.
- **A Server Built-in Agent's key or password** (Remove): the file, at once; the login's user and port stay.
- **Criterion:** its competition links.
- **Role:** its permission grants and its hierarchy links (as senior and as junior).
- **User:** their role assignments and their API keys. Roles they granted to others stay; those assignments just no longer name a grantor, and the audit log still shows who granted them. Keys they created for other users stay too, without a creator.

**Deleting a user linked to competitors** isn't refused. The competitors are unlinked first without losing anything: each one's own name, email and school become a copy of the user's, and data kept for published competitions stays, so every competition shows what it showed before. Each unlink is in the audit log.

**Removing from a competition is not deleting.** On the **Competitors** or **Criteria** tab of a competition's admin page, removing a competitor or criterion only unlinks it. The competitor or criterion remains, and so do its scores. An unlinked criterion's scores stop counting in that competition, on the chart and in the results table alike, and count again if you link it back.

## Deleting scores and competitions

The server checks publication again after it locks the rows for deletion or restoration. If publication finished first, the server returns HTTP 409 and keeps the rows where they are. A bulk deletion also requires the current competition name.

Scores aren't deleted along with anything else, but they can be deleted on purpose (spec 0024):

- **Scores**, with `DELETE_SCORING_RESULTS` (admins by default), on the competition page's **Score history**: one row with its corrections, or every row the filters match after typing the competition's name. Refused while the scores are published: `Scores of competition '<name>' are published. Turn off Publish Scores before changing scores.` If the filter matches a different number of rows than the summary showed: `The filter now matches <n> scores, not <m>. Reload the summary and try again.`
- **A competition with scores**, once it is archived, with the global `MANAGE_COMPETITIONS` and `DELETE_SCORING_RESULTS`, after typing its name. It disappears from normal lists at once. The server keeps its roles and keys until the purge. Restore brings the competition back in the archived state with its assignments. You must unarchive it before its active keys can record scores again.

The server compares the query parameter `competition_name` with the current name for both operations below.

| Operation | Required query parameters |
| :--- | :--- |
| `DELETE /v2/competition/{id}` for a competition with scores | `competition_name` |
| `DELETE /v2/scoring/history/competition/{competitionId}` for all matching scores | `competition_name`, `expected_count` |

If the name differs, the server returns HTTP 409. A bulk request without the name returns HTTP 400. A request to delete a single score does not need the name.

The system keeps the data until the purge. In the application, deleted scores can be restored with **Show deleted** → **Restore**, and deleted competitions under **Admin → Competitions → All competitions → Deleted** (`RESTORE_COMPETITIONS`), until the daily **purge** removes them for good after `DELETED_DATA_RETENTION_DAYS` (default 90; [operations/maintenance.md](../operations/maintenance.md)). The purge also removes a deleted competition's agents with their accounts and keys, its checks, runs, holds, scripts and target hosts, and then the competitors and criteria no other competition uses (with the competitors' personal data, unless a user or another competitor shares it). Schools always stay. If one deleted competition can't be purged, it stays under **Deleted** and can still be restored; the others are purged, and the next day's purge tries it again.

If deletion finishes before a pending **Unarchive** request, the request returns HTTP 404. Use **Restore** to bring the competition back in its archived state.

While a deleted competition waits for the purge, its name stays taken: `A deleted competition is called '<name>'. Restore it or wait until <date>.`

## If a different conflict message appears

The checks above cover the known cases. If something else blocks a delete, the database refuses it, and the app shows a message built from the database error. For example:

`Cannot delete or change this competition because recorded scores still refer to it. Remove those first.`

The `error` field is then `"Data conflict"` instead of `"Domain error"`.

The app still answers `409` and no data is lost. Report it, so that a proper check can be added.
