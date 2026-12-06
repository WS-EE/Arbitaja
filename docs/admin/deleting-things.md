# Deleting things

Audience: admins; developers changing deletes · Describes: the `EntityInUseException` classes in `pam`, `competition` and `scoring` (`core/domain/exception/`), `ManageCompetitionService`, `ManageSchoolService`, `ManageCompetitorService`, `ManageScoringCriterionService`, `CreateRoleService`, `UpdateUserService`, `common/web/DataIntegrityMessages` · Checked against code: 2026-12-06

Arbitaja **refuses** a delete that would remove recorded scores or leave other records pointing at nothing. Nothing is deleted along with it. The app shows a message that says what is in the way, and the API answers `409 Conflict` with that message:

```json
{"error": "Domain error", "message": "School 'Tallinn Polytechnic' is used by 3 people (competitors, users or signups) and cannot be deleted. Move them to another school first."}
```

The reason for refusing: scores are the record of a competition and can't be recreated, so a mistaken click must not destroy them. See `.ai/decisions/0003.*` and `.ai/decisions/0004.*`.

## What is refused, and what to do

| Deleting | Refused when | Message | What to do |
| :--- | :--- | :--- | :--- |
| Competition | scores have been recorded in it | `Competition '<name>' has recorded scores and cannot be deleted` | Keep it. Competitions with results are meant to stay. |
| Competitor | scores have been recorded for them | `Competitor <id> has recorded scores and cannot be deleted` | Keep them, or remove them only from the competition (see below). |
| Scoring criterion | scores have been recorded for it | `Scoring criterion '<name>' has recorded scores and cannot be deleted` | Keep it, or unlink it from competitions you are still setting up. |
| School | any competitor, user or pending signup belongs to it | `School '<name>' is used by <n> people (competitors, users or signups) and cannot be deleted. Move them to another school first.` | Change those people's school, or decline the signups, then delete. |
| Role `user` | always | `Role 'user' is given to every new user and cannot be deleted` | It can't be deleted. Change its permissions instead. |
| Any other role | it is assigned to users | `Role '<name>' is assigned to <n> users. Remove it from them before deleting the role.` | Remove the role from those users first. |
| User | they are the organizer of a competition | `User '<username>' is the organizer of <competitions>. Choose another organizer for those competitions before deleting the user.` | Edit those competitions and choose another organizer. |
| User | they have recorded scores | `User '<username>' has recorded scores and cannot be deleted` | Keep the account, and remove its roles if it should lose access. |

## What a delete removes when it is allowed

- **Competition:** its competitor and criterion links. Not the competitors or criteria themselves.
- **Competitor:** their competition links and scoring groups.
- **Criterion:** its competition links.
- **Role:** its permission and parent/child links.

**Removing from a competition is not deleting.** On a competition's **Edit Competitors** or **Edit Criteria** page, removing a competitor or criterion only unlinks it. The competitor or criterion remains, and so do its scores.

## If a different conflict message appears

The checks above cover the known cases. If something else blocks a delete, the database refuses it, and the app shows a message built from the database error. For example:

`Cannot delete or change this competition because recorded scores still refer to it. Remove those first.`

The `error` field is then `"Data conflict"` instead of `"Domain error"`.

The app still answers `409` and no data is lost. Report it, so that a proper check can be added.
