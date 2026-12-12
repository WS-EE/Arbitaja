# Competition Management (Hexagonal)

Competitions (with archiving, soft delete, restore and the daily purge, spec 0024), competitors, competition membership and schools, built in the same hexagonal style as PAM and Scoring.

What the 409 delete refusals mean for users is in `docs/admin/deleting-things.md`; the permission keys are explained in `docs/admin/users-roles-permissions.md`.

## Structure

- `adapter/in/web`: REST controllers, request/response DTOs, the `@RequiresCompetitionPermission` AOP guard, and the exception handler
- `core/port/in`: use-case interfaces for reads and writes
- `core/application`: use-case implementations
- `core/domain`: domain models and domain exceptions (`EntityNotFoundException`, `DuplicateEntityException`, `EntityInUseException`, …)
- `core/port/out`: output ports
- `adapter/out/persistence`: JPA entities, repositories and persistence adapters
- `adapter/out/security`: delegates permission checks to PAM
- `adapter/out/purge`: gateways to scoring's and PAM's purge ports
- `adapter/in/scheduling`: `DeletedDataPurgeJob`, the daily purge (`app.deleted-data.purge-cron`)

## Endpoints

Competitions live under `/v2/competition`:

- `GET /v2/competition` (paged; `search`, `status`, `page`, `size`, `sort`)
- `GET /v2/competition/{id}`

  Both are public. Each competitor carries `display_name` (from `public_display_name_type`, `CompetitionCompetitor.displayName`); `full_name` and `alias` are filled only for callers with `VIEW_COMPETITORS`, and `organizer.username` only with `VIEW_USERS` (`CompetitionWebMapper.Viewer`, spec 0015). Every endpoint returning `CompetitionResponse` applies the same rule.
- `GET /v2/competition/by-name?name=...`
- `GET /v2/competition/competitor/{competitorId}`: every competition the competitor is in, newest first
- `POST /v2/competition`
- `PUT /v2/competition/{id}`: `MANAGE_COMPETITIONS` **in this competition** (an `organiser` there is enough)
- `DELETE /v2/competition/{id}`: without scores, removes the competition with its competitor memberships, criterion links, revoked or expired API keys limited to it, and its check setup and runs; **409** while users hold a role in it (agents' accounts count) or API keys limited to it still work. With scores, it must be archived (**409** otherwise) and the caller needs `DELETE_SCORING_RESULTS` globally; it is only marked deleted, and its name stays taken until the purge (`decisions/0027.*`).
- `POST /v2/competition/{id}/archive`: `ARCHIVE_COMPETITIONS` in this competition; only after the end time with published scores. An archived competition refuses changes (409).
- `POST /v2/competition/{id}/unarchive`: `UNARCHIVE_COMPETITIONS` globally
- `GET /v2/competition/deleted` (paged) and `POST /v2/competition/{id}/restore`: `RESTORE_COMPETITIONS` globally; a restored competition comes back archived
- `POST /v2/competition/{competitionId}/competitors/{competitorId}`, `PUT /v2/competition/{competitionId}/competitors`, `DELETE /v2/competition/{competitionId}/competitors/{competitorId}`: `MANAGE_COMPETITIONS` in this competition

`POST` and `DELETE` of a competition need `MANAGE_COMPETITIONS` globally. `organizer_id` is a display and contact field and grants nothing.

`POST` and `PUT` run `Competition.validateTimes()` (spec 0019) and answer `400` (`ValidationException`) when `start_time` or `end_time` is missing, the end isn't after the start, or a `score_showtime` is outside start … end.

Competitors live under `/v2/competitor`:

- `GET /v2/competitor` (paged)
- `GET /v2/competitor/{id}`
- `GET /v2/competitor/competition/{competitionId}`
- `POST /v2/competitor`, `PUT /v2/competitor/{id}`: a competitor who is also a user shares the user's personal data (spec 0020, `decisions/0017.*`). A user's email on an unlinked competitor is refused (409); `link_to_user: true` (or a user's `personal_data_id`) links them, which `ManageCompetitorService` checks through `CompetitorUserLinkGatewayPort` (PAM: `ASSIGN_ROLES` plus outranking the user) and audits as `COMPETITOR_LINKED_TO_USER`. `PUT` writes changed name, email and school to the existing personal data; for a user's personal data that needs `MANAGE_USERS` plus outranking.
- `DELETE /v2/competitor/{id}`: also removes the competitor's competition memberships, check runs and holds. Returns **409** if any scores have been recorded for the competitor, or it is in a deleted competition.

Schools live under `/v2/schools`:

- `GET /v2/schools`
- `GET /v2/schools/{id}`
- `POST /v2/schools`
- `PUT /v2/schools/{id}`
- `DELETE /v2/schools/{id}`: returns **409** while any competitor, user or signup belongs to the school
