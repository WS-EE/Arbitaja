# Specs: what to build next

Before work starts, copy `_template.md` to one file for each feature or change. Agree on the acceptance criteria with the user.

## File names carry the status

Use `NNNN.status.short-name.md`, for example `0001.ready.competitor-self-service.md`. Assign numbers in sequence. Do not use a number again. Keep the status out of the text.

| Status | When to use it |
| :--- | :--- |
| `draft` | Under discussion. Start work only at the user's request. |
| `ready` | The user agreed. Work can start. |
| `in-progress` | Work started on the branch in the header. Read the spec before you change that area. |
| `done` | Implementation is complete. The spec gives acceptance results or reasons for exceptions (`decisions/0018.*`). |
| `dropped` | No further work. Give the reason in one line for future proposals. |

## Folders: active and inactive

Keep only `draft`, `ready` and `in-progress` specs in `.ai/specs/`. Keep only `done` and `dropped` specs in `.ai/specs/inactive/` (`decisions/0022.*`). Read these only for history. See `.ai/rules/` for current behavior.

Refer to the number (`specs/0017.*`). Look in the two folders. Use `ls .ai/specs` for current work. To find applicable specs, run `ls .ai/specs/*.ready.* .ai/specs/*.in-progress.*`.

These commands must give no output.

```bash
ls .ai/specs/*.done.* .ai/specs/*.dropped.* 2>/dev/null
ls .ai/specs/inactive/ | grep -Ev '\.(done|dropped)\.'
```

## How agents use specs

1. Before work, read applicable `ready` and `in-progress` specs. Follow them. If a request conflicts with a spec, get the user's decision. Update the spec accordingly.
2. At the start, change `ready` to `in-progress`. Add the branch to the header.
3. For a lasting design choice, record the reason in `.ai/decisions/`.
4. At completion, mark each criterion you met. Record deviations. Update `.ai/rules/` for changed behavior (see `rules/documentation.md`).
5. Set `Done in:` to the branch and commits or the PR. Mark the spec `done` on that branch before the merge.

For each status change, rename the file with `git mv`. Keep the number and short name. Move finished or dropped specs to `inactive/` in the same commit. Move reopened specs back. Update the index.

## Index

| # | Spec | Status |
| :--- | :--- | :--- |
| 0001 | Shared `docs/` for people and agents | done |
| 0002 | Replace HTTP 500 with 400 for invalid requests and 401 for anonymous requests | done |
| 0003 | Move agent documentation to `.ai/` and adapt skills | done |
| 0004 | reCAPTCHA on login and signup (issue #3) | dropped |
| 0005 | Full role-based access control (RBAC, issue #7) | done |
| 0006 | Only API DTOs in Swagger (issue #18) | done |
| 0007 | Admins create users and admins (issue #23) | done |
| 0008 | Full-screen competition chart or table (issue #26) | done |
| 0009 | Automatic dashboard refresh and floating-point totals (issue #27) | done |
| 0010 | Chart of backend totals (issue #33) | done |
| 0011 | Criterion points for each competitor (issue #34) | done |
| 0012 | Delete dialog for the selected row (issue #35) | done |
| 0013 | Remove competitors or criteria from a competition (issue #36) | done |
| 0014 | Pagination for remaining tables (issue #37) | done |
| 0015 | Protect personal data on public competition endpoints | done |
| 0016 | Permission limits on edits to other accounts | done |
| 0017 | Scores for linked criteria only and equal chart and table totals | done |
| 0018 | Safe production defaults | done |
| 0019 | Server checks of competition times | done |
| 0020 | Conflict of interest by person across records | done |
| 0021 | Production proxy, cookies and headers | done |
| 0022 | Independent E2E test data | done |
| 0023 | Scoring agents check work and record points | done |
| 0024 | Score history, archives and deletion of competitions with scores | done |
| 0025 | Latest versions of all dependencies | done |
| 0026 | Same cutoff for criteria and chart | done |
| 0027 | Scores outside changed competition times | done |
| 0028 | Distinct chart colors for many competitors | done |
| 0029 | View, edit and delete score history (part of 0024) | dropped |
| 0030 | Agent selection, agent edits and competition admin screens | done |
| 0031 | Request validation and logs without secrets | done |
| 0032 | Shared backend helpers | done |
| 0033 | Common date format, API error handling and frontend components | done |
| 0034 | Link competitors to users and keep competition data | done |
| 0035 | Scores on Checks, output and reasons in score history | done |
| 0036 | Duplicate users and signups, agent accounts and audit | done |
| 0037 | Stricter production images and agent configuration | done |
| 0038 | Access limits for email changes, role removal and key revocation | done |
| 0039 | No human scores after publication | done |
| 0040 | Agent batches cannot replace human scores at the same time | done |
| 0041 | Unknown rows must not prevent competition deletion or purge | done |
| 0042 | Browser setup of a built-in scoring agent for all competitions | done |
| 0043 | Decision validation | done |
