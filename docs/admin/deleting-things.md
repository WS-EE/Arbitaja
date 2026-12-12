# Deleting things

Audience: admins; developers changing deletes · Describes: the `EntityInUseException` classes in `pam`, `competition` and `scoring` (`core/domain/exception/`), `ManageCompetitionService` (with `CompetitionRepositoryPort`'s role-assignment and API-key counts), `ManageSchoolService`, `ManageCompetitorService`, `ManageScoringCriterionService`, `CreateRoleService` (with `RoleHierarchyRepositoryPort.findSeniors` and `SodConstraintRepositoryPort.findNamesContainingRole`), `UpdateUserService`, `common/web/DataIntegrityMessages` · Checked against code: 2026-12-09

Arbitaja **refuses** a delete that would remove recorded scores or leave other records pointing at nothing. Nothing is deleted along with it. The app shows a message that says what is in the way, and the API answers `409 Conflict` with that message:

```json
{"error": "Domain error", "message": "School 'Tallinn Polytechnic' is used by 3 people (competitors, users or signups) and cannot be deleted. Move them to another school first."}
```

The reason for refusing: scores are the record of a competition and can't be recreated, so a mistaken click must not destroy them. See `.ai/decisions/0003.*` and `.ai/decisions/0010.*`.

## What is refused, and what to do

| Deleting | Refused when | Message | What to do |
| :--- | :--- | :--- | :--- |
| Competition | scores have been recorded in it | `Competition '<name>' has recorded scores and cannot be deleted` | Keep it. Competitions with results are meant to stay. |
| Competition | users hold a role in it (judge, organiser) | `Competition '<name>' has <n> role assignments (such as judges or organisers). Remove them on the users' pages before deleting the competition.` | Remove those competition roles on each user's edit page. |
| Competition | API keys limited to it still work | `Competition '<name>' has <n> active API keys limited to it. Revoke them before deleting the competition.` | Revoke them under **Admin → Users → API keys**. |
| Competitor | scores have been recorded for them | `Competitor <id> has recorded scores and cannot be deleted` | Keep them, or remove them only from the competition (see below). |
| Scoring criterion | scores have been recorded for it | `Scoring criterion '<name>' has recorded scores and cannot be deleted` | Keep it, or unlink it from competitions you are still setting up. |
| School | any competitor, user or pending signup belongs to it | `School '<name>' is used by <n> people (competitors, users or signups) and cannot be deleted. Move them to another school first.` | Change those people's school, or decline the signups, then delete. |
| A system role (`user`, `admin`, `scorer`) | always | `Role '<name>' is a system role and cannot be deleted` | It can't be deleted. Change its permissions instead. Renaming it is refused too: `Role '<name>' is a system role and cannot be renamed`. |
| Any other role | it is in a separation-of-duties set | `Role '<name>' is in separation-of-duties sets <sets>. Remove it from them before deleting the role.` | Edit those sets under **Admin → Users → Separation of duties**. |
| Any other role | another role inherits it | `Role '<name>' is inherited by <roles>. Remove it from their inherited roles before deleting it.` | On those roles' edit pages, untick it under **Inherits**. |
| Any other role | it is assigned to users | `Role '<name>' is assigned to <n> users. Remove it from them before deleting the role.` | Remove the role from those users first. |
| User | they are the organizer of a competition | `User '<username>' is the organizer of <competitions>. Choose another organizer for those competitions before deleting the user.` | Edit those competitions and choose another organizer. |
| User | they have recorded scores | `User '<username>' has recorded scores and cannot be deleted` | Keep the account, and remove its roles if it should lose access. Revoking its API keys, or turning off its password login, also stops it. |
| User | they are the last user who can both assign and manage roles | `This change would leave no user who can both assign roles and manage roles (ASSIGN_ROLES and MANAGE_ROLES). …` | Give another user those permissions first. |

## What a delete removes when it is allowed

- **Competition:** its competitor and criterion links, and the revoked or expired API keys limited to it. Not the competitors or criteria themselves.
- **Competitor:** their competition links and scoring groups.
- **Criterion:** its competition links.
- **Role:** its permission grants and its hierarchy links (as senior and as junior).
- **User:** their role assignments and their API keys. Roles they granted to others stay; those assignments just no longer name a grantor, and the audit log still shows who granted them. Keys they created for other users stay too, without a creator.

**Removing from a competition is not deleting.** On a competition's **Edit Competitors** or **Edit Criteria** page, removing a competitor or criterion only unlinks it. The competitor or criterion remains, and so do its scores. An unlinked criterion's scores stop counting in that competition, on the chart and in the results table alike, and count again if you link it back.

## If a different conflict message appears

The checks above cover the known cases. If something else blocks a delete, the database refuses it, and the app shows a message built from the database error. For example:

`Cannot delete or change this competition because recorded scores still refer to it. Remove those first.`

The `error` field is then `"Data conflict"` instead of `"Domain error"`.

The app still answers `409` and no data is lost. Report it, so that a proper check can be added.
