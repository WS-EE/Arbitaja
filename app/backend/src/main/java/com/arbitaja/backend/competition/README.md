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

- `GET /v2/competition` (paged; `search`, `status`, `page`, `size`, `sort`). `status` is `all`, `upcoming`, `ongoing` or `finished`, in any case, or left out for all; anything else is 400 (`GetCompetitionService`).
- `GET /v2/competition/{id}`

  Both are public. Each competitor carries `display_name` (from `public_display_name_type`, `CompetitionCompetitor.displayName`); `full_name` and `alias` are filled only for callers with `VIEW_COMPETITORS`, and `organizer.username` only with `VIEW_USERS` (`CompetitionWebMapper.Viewer`, spec 0015). Every endpoint returning `CompetitionResponse` applies the same rule.
- `GET /v2/competition/by-name?name=...`
- `GET /v2/competition/competitor/{competitorId}`: every competition the competitor is in, newest first
- `POST /v2/competition`: with the built-in agent on, also gives the new competition the Server Built-in Agent (through `adapter/out/scoring`, spec 0042)
- `PUT /v2/competition/{id}`: `MANAGE_COMPETITIONS` **in this competition** (an `organiser` there is enough). Valid times are always accepted; the response adds `scores_before_start` and `scores_after_end`, the current scores now outside the times (spec 0027).
- `GET /v2/competition/{id}/scores-outside?start_time=&end_time=`: `MANAGE_COMPETITIONS` in this competition; read-only counts of current scores before `start_time` (with the earliest) and after `end_time` (with the latest), for the form's confirmation before saving new times. `400` for times `validateTimes()` refuses. The counts come from `scoring_history` through `CompetitionScoreTimesPort` (spec 0027).
- `DELETE /v2/competition/{id}`: without scores, removes the competition with its competitor memberships, criterion links, revoked or expired API keys limited to it, and its check setup and runs; **409** while users hold a role in it (agents' accounts count, except the Server Built-in Agent's) or API keys limited to it still work. With scores, it must be archived (**409** otherwise) and the caller needs `DELETE_SCORING_RESULTS` globally. The query parameter `competition_name` must match the current name exactly (HTTP 409 otherwise). Then it is only marked deleted, and its name stays taken until the purge (`decisions/0027.*`).
- `POST /v2/competition/{id}/archive`: `ARCHIVE_COMPETITIONS` in this competition; only after the end time with published scores. An archived competition refuses changes (409).
- `POST /v2/competition/{id}/unarchive`: `UNARCHIVE_COMPETITIONS` globally
- `GET /v2/competition/deleted` (paged) and `POST /v2/competition/{id}/restore`: `RESTORE_COMPETITIONS` globally; a restored competition comes back archived
- `POST /v2/competition/{competitionId}/competitors/{competitorId}`, `PUT /v2/competition/{competitionId}/competitors`, `DELETE /v2/competition/{competitionId}/competitors/{competitorId}`: `MANAGE_COMPETITIONS` in this competition

`POST` and `DELETE` of a competition need `MANAGE_COMPETITIONS` globally. `organizer_id` is a display and contact field and grants nothing.

`POST` and `PUT` run `Competition.validateTimes()` (spec 0019) and answer `400` (`ValidationException`) when `start_time` or `end_time` is missing, the end isn't after the start, or a `score_showtime` is outside start … end.

Competitors live under `/v2/competitor`:

- `GET /v2/competitor` (paged; `user_id=` lists the competitors linked to that user), `GET /v2/competitor/{id}`, `GET /v2/competitor/competition/{competitionId}`: `personal_data` is the current data (the linked user's, else the competitor's own, from the `competitor_person` view), and `user` names the linked user. The roster of a deleted competition returns HTTP 404.
- `POST /v2/competitor`, `PUT /v2/competitor/{id}`: a competitor keeps its own personal data; `user_id` on `POST` creates it linked, with a copy of the user's data. `PUT` of a linked competitor refuses a changed name, email or school (409). A user's email on an unlinked competitor is allowed (spec 0034, `decisions/0035.*`).
- `PUT /v2/competitor/{id}/user` (body `user_id`), `DELETE /v2/competitor/{id}/user`: link and unlink (`MANAGE_COMPETITORS`, then PAM through `CompetitorUserLinkGatewayPort`: `ASSIGN_ROLES` plus outranking the user; audited `COMPETITOR_LINKED_TO_USER` / `COMPETITOR_UNLINKED_FROM_USER`). Linking keeps the competitor's own data on its memberships of published, archived and deleted competitions where it differs from the user's (`competitor_competition.kept_*`); unlinking removes it. Relinking to another user needs an unlink first (409).
- `GET /v2/competitor/{id}/user-link-preview?user_id=`: the differing fields and the competitions that would keep the competitor's data (the same permissions as linking)
- `GET /v2/competitor/possible-users?email=&full_name=`: users with that email or full name, for the form's **Possible user** hint (`MANAGE_COMPETITORS` and `VIEW_USERS`)
- `DELETE /v2/competitor/{id}`: also removes the competitor's competition memberships, check runs and holds. Returns **409** if any scores have been recorded for the competitor, or it is in a deleted competition.

Schools live under `/v2/schools`:

- `GET /v2/schools`
- `GET /v2/schools/{id}`
- `POST /v2/schools`
- `PUT /v2/schools/{id}`
- `DELETE /v2/schools/{id}`: returns **409** while any competitor, user or signup belongs to the school
