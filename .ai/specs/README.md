# Specs: what to build next

One file per feature or change, written before the work starts, so the user and the agent agree on what "done" means. Copy `_template.md` to start one.

## File names carry the status

`NNNN.status.short-name.md`, for example `0001.ready.competitor-self-service.md`. Numbers follow the order specs were written and are never reused. When the status changes, rename the file (same number and short name) and update the index below. The status in the name is the only place the status lives; don't repeat it inside the file.

| Status | Does it apply? | Meaning |
| :--- | :--- | :--- |
| `draft` | Not yet | Being written or discussed. Don't implement it unless the user asks. |
| `ready` | **Yes, next work** | The user agreed to it, and it can be picked up. |
| `in-progress` | **Yes, being built** | Someone is implementing it; the header names the branch. Read it before touching the same area. |
| `done` | No (history), in `inactive/` | Finished on the branch it was built on: implemented, and its acceptance criteria checked or explained. The header names that branch and its commits (or the PR, once there is one), and the file lists deviations. It doesn't wait for the merge (`decisions/0018.*`). Current behaviour is in `.ai/rules/`, not here. |
| `dropped` | No, in `inactive/` | Not doing it; one line says why, so it isn't proposed again without that context. |

## Folders: active and inactive

- **`.ai/specs/`** holds the active specs: `draft`, `ready` and `in-progress`. `ls .ai/specs` shows only work that is planned or underway.
- **`.ai/specs/inactive/`** holds the `done` and `dropped` specs. They are history: read one only to learn why something was built the way it was (`decisions/0022.*`).

A spec moves to `inactive/` in the same commit that renames it to `done` or `dropped` (`git mv`), and moves back if it is reopened. Every `done` and `dropped` spec is in `inactive/`, and every spec in `inactive/` is `done` or `dropped`. References use the number only (`specs/0017.*`), so they stay valid in either folder; look in both.

Check that nothing is in the wrong folder (both commands print nothing):

```bash
ls .ai/specs/*.done.* .ai/specs/*.dropped.* 2>/dev/null
ls .ai/specs/inactive/ | grep -Ev '\.(done|dropped)\.'
```

To see what is planned or underway: `ls .ai/specs/*.ready.* .ai/specs/*.in-progress.*`

## How agents use specs

- Before starting work, check for a `ready` or `in-progress` spec that covers it, and follow it.
- If the user's request and the spec disagree, ask which one wins, and update the spec to match the answer.
- Starting a spec: rename it `ready` → `in-progress` and fill in the branch.
- Finishing a spec:
  - tick the acceptance criteria you met and write down deviations
  - rename it to `done` and move it to `inactive/` (`git mv`) on the branch you finished it on, in that branch's own commits, and fill in `Done in:` with the branch and commits (or the PR); don't wait for the merge
  - update `.ai/rules/` for any behaviour that changed (see `rules/documentation.md`)
- A spec that makes a lasting design choice should also get a decision record in `.ai/decisions/`. The spec says what to build; the decision record says why, and it outlives the spec.

## Index

Keep this list in step with the files.

| # | Spec | Status |
| :--- | :--- | :--- |
| 0001 | `docs/` as shared reference for people and agents | done |
| 0002 | Reject bad and anonymous requests with 400 and 401, not 500 | done |
| 0003 | Move the agent docs to `.ai/` and adapt the skills | done |
| 0004 | reCAPTCHA on login and signup (issue #3) | dropped |
| 0005 | Full role-based access control (RBAC) (issue #7) | done |
| 0006 | Swagger shows only what the API needs (issue #18) | done |
| 0007 | Admins add users, including admins (issue #23) | done |
| 0008 | Open the competition chart or table full screen (issue #26) | done |
| 0009 | Dashboard auto refresh and float totals (issue #27) | done |
| 0010 | Score chart draws the totals the backend returns (issue #33) | done |
| 0011 | Show criterion points per competitor (issue #34) | done |
| 0012 | Delete modal acts on the row that was clicked (issue #35) | done |
| 0013 | Remove a competitor or criterion from a competition (issue #36) | done |
| 0014 | Page the tables that still list everything (issue #37) | done |
| 0015 | Public competition endpoints stop exposing personal data | done |
| 0016 | Editing another user's account follows the escalation rule | done |
| 0017 | Scores only for linked criteria, and the chart and table agree | done |
| 0018 | Safe defaults for a production start | done |
| 0019 | Competition times are checked on the server | done |
| 0020 | Conflict of interest follows the person, not a database row | done |
| 0021 | Production proxy, cookies and headers | done |
| 0022 | E2E tests make their own data instead of taking "the first" row | done |
| 0023 | Scoring agents check competitors' work and record points | done |
| 0024 | Score history, archiving, and deleting competitions with scores | done |
| 0025 | Update every dependency to its latest version | done |
| 0026 | Per-criterion results use the same cutoff as the chart | done |
| 0027 | Editing competition times leaves scores outside them | done |
| 0028 | Chart colours stay distinct with many competitors | done |
| 0029 | View, edit and delete a competition's score history (merged into 0024) | dropped |
| 0030 | Agent routing, editable agents and competition admin screens | done |
| 0031 | Request validation and no secrets in logs | done |
| 0032 | Shared backend helpers instead of copies | done |
| 0033 | One date format, one way to handle failed API calls, and shared pieces in the frontend | done |
| 0034 | Competitors link to users without losing their competition data | done |
| 0035 | The Checks tab shows the recorded score, and score history keeps the output and a reason | done |
| 0036 | Users and signups: duplicates, agent accounts and audit | done |
| 0037 | Production images and the agent's configuration are stricter | done |
| 0038 | Access rules can't be sidestepped by editing your email, removing roles or revoking keys | done |
| 0039 | No scores from people after the scores are published | done |
| 0040 | Agent batches never overwrite a person's score recorded at the same moment | done |
| 0041 | Deleting and purging competitions can't be stopped by rows they don't know | done |
| 0042 | Arbitaja starts its own scoring agent, set up from the browser and available to every competition | done |
| 0043 | Decisions validation | draft |
