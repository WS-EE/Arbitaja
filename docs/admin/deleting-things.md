# Deleting things

Audience: admins and developers who change deletion rules · Describes: the `EntityInUseException` classes in `pam`, `competition` and `scoring` (`core/domain/exception/`), `ManageCompetitionService` (with `CompetitionRepositoryPort`'s role-assignment and API-key counts), `ManageSchoolService`, `ManageCompetitorService`, `ManageScoringCriterionService`, `CreateRoleService` (with `RoleHierarchyRepositoryPort.findSeniors` and `SodConstraintRepositoryPort.findNamesContainingRole`), `UpdateUserService`, `ManageScoringChecksService`, `ManageScoringAgentsService`, `ManageScoringHistoryService`, `BuiltinAgentService`, `PurgeDeletedDataService`, `common/web/DataIntegrityMessages` · Checked against code: 2026-12-24

Arbitaja blocks deletions that would also delete scores or leave broken references. It deletes nothing. The app identifies the cause. The API returns `409 Conflict` with the same message.

```json
{"error": "Domain error", "message": "School 'Tallinn Polytechnic' is used by 3 people (competitors, users or signups) and cannot be deleted. Move them to another school first."}
```

Scores cannot be reconstructed. Use the [score and competition deletion procedures](#deleting-scores-and-competitions). **Until the purge, all deletion checks treat deleted scores as recorded scores.** Restoration requires the original competitor, criterion, competition and user who recorded the score. See `.ai/decisions/0024.*`, `.ai/decisions/0027.*` and `.ai/decisions/0010.*`.

## What is refused, and what to do

| Deleting | Refused when | Message | What to do |
| :--- | :--- | :--- | :--- |
| Competition | Unarchived competition with scores | `Competition '<name>' has recorded scores. Archive it first.` | After the competition ends, publish the scores. Archive the competition before deletion. |
| Competition without scores | Competition roles such as judge or organizer (except the Server Built-in Agent) | `Competition '<name>' has <n> role assignments (such as judges or organisers). Remove them on the users' pages before deleting the competition.` | Remove each assignment on the user's edit page. |
| Competition without scores | Active competition API keys (except the Server Built-in Agent's key) | `Competition '<name>' has <n> active API keys limited to it. Revoke them before deleting the competition.` | Revoke them under **Admin → Access → API keys**. |
| Competition edits | Archive blocks edits to times, competitors and criterion links | `Competition '<name>' is archived. Unarchive it before changing it.` | Select **Unarchive** before edits. You can delete the archived competition. |
| Competitor | Recorded scores | `Competitor <id> has recorded scores and cannot be deleted` | Keep the competitor or remove only the competition link. |
| Competitor | Membership in a deleted competition | `Competitor <id> is in the deleted competition '<name>' and cannot be deleted until it is purged on <date>.` | Wait for the purge. It removes unused competitors. |
| Scoring criterion | Recorded scores | `Scoring criterion '<name>' has recorded scores and cannot be deleted` | Keep the criterion or unlink it during setup. |
| Scoring criterion | A check uses the criterion | `Scoring criterion '<name>' is tested by <n> scoring check(s). Delete them in the competitions' check setup first.` | Delete the check first. |
| Scoring criterion | An archived or deleted competition links the criterion | `Competition '<name>' is archived. …` or `Scoring criterion '<name>' is used by the deleted competition '<name>' and cannot be changed this way until it is purged on <date>.` | Unarchive the competition or wait for the purge. |
| Target host | Checks use the host | `Target host '<name>' is used by <n> check(s). Change or delete them first.` | Change the host in each check or delete those checks. |
| Target host | Scores refer to the host | `Target host '<name>' cannot be deleted because recorded scores refer to it` | Keep the host. |
| Script | Checks use the script | `Script '<name>' is used by <n> check(s). Change or delete them first.` | Change the script in each check or delete those checks. |
| Check | The check recorded scores | `The check of criterion '<name>' recorded scores and cannot be deleted. Change it instead.` | Change the script, host or rule. |
| Scoring agent | Default agent with another standalone agent available | `Scoring agent '<name>' is the competition's default agent. Make another agent the default first.` | Select **Make default** on another agent first. |
| Scoring agent | Checks specify this agent. For the last standalone default, checks that use either default mode also count. | `Scoring agent '<name>' runs <n> check(s). Give them another agent or delete them first.` | Assign another agent or delete the checks. |
| Scoring agent | A competitor uses this agent as default | `Scoring agent '<name>' is the default agent of <n> competitor(s). Give them another agent first.` | In **Edit**, clear the competitor selection or select those competitors on another agent. |
| Scoring agent | The agent recorded scores | `Scoring agent '<name>' recorded scores and cannot be deleted. Disable it instead.` | Disable the agent. Its key stops immediately. |
| Scoring agent | Server Built-in Agent (spec 0042) | `The Server Built-in Agent can't be deleted: disable it instead.` | In **Edit**, clear **Enabled** to stop checks in this competition. |
| Check or agent settings | Archived competition | `Competition '<name>' is archived. Unarchive it before changing it.` | Unarchive the competition first. |
| School | A competitor, user or pending signup uses the school | `School '<name>' is used by <n> people (competitors, users or signups) and cannot be deleted. Move them to another school first.` | Change their school or decline the signup before deletion. |
| A system role (`user`, `admin`, `scorer`) | Always | `Role '<name>' is a system role and cannot be deleted` | Change permissions if necessary. A rename also fails with `Role '<name>' is a system role and cannot be renamed`. |
| Any other role | Membership in a separation-of-duties set | `Role '<name>' is in separation-of-duties sets <sets>. Remove it from them before deleting the role.` | Edit the sets under **Admin → Access → Separation of duties**. |
| Any other role | Another role inherits this role | `Role '<name>' is inherited by <roles>. Remove it from their inherited roles before deleting it.` | On each senior role's edit page, clear the selection under **Inherits**. |
| Any other role | Users have this role | `Role '<name>' is assigned to <n> users. Remove it from them before deleting the role.` | Remove their assignments first. |
| User | Competition organizer | `User '<username>' is the organizer of <competitions>. Choose another organizer for those competitions before deleting the user.` | Select another organizer for each competition. |
| User | Organizer of a deleted competition | `User '<username>' is the organizer of the deleted competition '<name>'. It is removed by the purge on <date>, or restore it and choose another organizer.` | Wait for the purge or restore the competition under **Admin → Competitions → All competitions → Deleted**. To delete it again, first change the organizer. |
| User | Scoring agent account (`agent-<competition>-<name>`) | `User '<username>' is the account of scoring agent '<name>' in competition '<competition>'. Delete the agent on the competition admin page instead.` | Delete the agent on the competition admin page (**Agents**). This removes its account and keys. Renames also fail on **Users** (`… Rename the agent instead.`). |
| User | The user recorded scores | `User '<username>' has recorded scores and cannot be deleted` | Keep the account. To prevent access, remove roles, revoke API keys or disable password login as applicable. |
| User | Last user who can assign and manage roles | `This change would leave no user who can both assign roles and manage roles (ASSIGN_ROLES and MANAGE_ROLES). …` | Give both permissions to another user first. |

## What a delete removes when it is allowed

| Item | Data that Arbitaja also removes |
| :--- | :--- |
| Competition without scores | Competitor and criterion links, expired or revoked competition keys, runs, checks, scripts, target hosts and holds (including holds after a score purge). Competitors and criteria remain. Delete registered standalone agents first because their role assignments block deletion. The Server Built-in Agent does not block deletion. Its account, key, key file, logins and host keys go with the competition. |
| Competitor | Competition links, runs and holds |
| Scoring agent | Script account, role assignment and API keys |
| Target host | Its Server Built-in Agent logins, key files and password files |
| Server Built-in Agent key or password (**Remove**) | The file goes immediately. The login user and port stay. |
| Criterion | Competition links |
| Role | Permission grants and hierarchy links in the two directions |
| User | Role assignments and API keys. Grants and keys for others stay without a grantor or creator. The audit log keeps the grantor. |

Links to competitors do not block user deletion. Arbitaja copies the user's name, email and school to each competitor before it removes the links. It logs each removal and keeps the data for published competitions. All competition results stay the same.

On the competition admin page, **Competitors** and **Criteria** remove only links. The records and scores remain. The chart and results table exclude an unlinked criterion until you link it again.

## Deleting scores and competitions

### Scores

On **Score history**, `DELETE_SCORING_RESULTS` (admins by default) permits deletion of a score with its corrections or all matching scores (spec 0024). For all matches, enter the current competition name.

Published scores prevent deletion and restoration. The server checks publication again after it locks the rows. If publication finishes first, the rows stay in place. HTTP 409 identifies the conflict.

- `Scores of competition '<name>' are published. Turn off Publish Scores before changing scores.`
- `The filter now matches <n> scores, not <m>. Reload the summary and try again.` The count differs from the summary.

### Competitions with scores

Archive the competition first. Deletion requires global `MANAGE_COMPETITIONS` and `DELETE_SCORING_RESULTS`. Enter the current competition name. The competition disappears from ordinary lists immediately. Assignments and keys stay until the purge.

If deletion finishes before a pending **Unarchive** request, the server returns HTTP 404. **Restore** returns the archived competition with its assignments. Unarchive it before active keys can record scores again. The name stays reserved until the purge.

`A deleted competition is called '<name>'. Restore it or wait until <date>.`

### API parameters

| Operation | Required query parameters |
| :--- | :--- |
| `DELETE /v2/competition/{id}` for a competition with scores | `competition_name` |
| `DELETE /v2/scoring/history/competition/{competitionId}` for all matching scores | `competition_name`, `expected_count` |

The server compares `competition_name` with the current name. A mismatch returns HTTP 409. Bulk deletion without the name returns HTTP 400. Single score deletion needs no name.

### Restoration and purge

- For scores, select **Show deleted → Restore**.
- For competitions, open **Admin → Competitions → All competitions → Deleted** (`RESTORE_COMPETITIONS`). Select **Restore**.

The [daily purge](../operations/maintenance.md) permanently removes deleted data after `DELETED_DATA_RETENTION_DAYS` (default 90). For deleted competitions, this includes agents, accounts, keys, checks, runs, holds, scripts and target hosts. The purge then removes competitors and criteria that no other competition uses. It removes competitor personal data unless another competitor or user shares it. Schools remain.

If one purge fails, that competition stays restorable under **Deleted**. The purge continues with other competitions and tries again the next day.

## If a different conflict message appears

If the database blocks a deletion after these checks, the app shows the cause. One possible message follows.

`Cannot delete or change this competition because recorded scores still refer to it. Remove those first.`

The API returns `409` with `"Data conflict"` in `error` in place of `"Domain error"`. All data remains intact. Report the message so developers can add a check.
