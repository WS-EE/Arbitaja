# Specs: what to build next

One file per feature or change, written before the work starts, so the user and the agent agree on what "done" means. Copy `_template.md` to start one.

## File names carry the status

`NNNN.status.short-name.md`, for example `0001.ready.competitor-self-service.md`. Numbers follow the order specs were written and are never reused. When the status changes, rename the file (same number and short name) and update the index below. The status in the name is the only place the status lives; don't repeat it inside the file.

| Status | Does it apply? | Meaning |
| :--- | :--- | :--- |
| `draft` | Not yet | Being written or discussed. Don't implement it unless the user asks. |
| `ready` | **Yes, next work** | The user agreed to it, and it can be picked up. |
| `in-progress` | **Yes, being built** | Someone is implementing it; the header names the branch. Read it before touching the same area. |
| `done` | No (history) | Merged. The header names the PR or commit, and the file lists deviations. Current behaviour is in `.ai/rules/`, not here. |
| `dropped` | No | Not doing it; one line says why, so it isn't proposed again without that context. |

To see what is planned or underway: `ls .ai/specs/*.ready.* .ai/specs/*.in-progress.*`

## How agents use specs

- Before starting work, check for a `ready` or `in-progress` spec that covers it, and follow it.
- If the user's request and the spec disagree, ask which one wins, and update the spec to match the answer.
- Starting a spec: rename it `ready` → `in-progress` and fill in the branch.
- Finishing a spec:
  - tick the acceptance criteria you met and write down deviations
  - rename it to `done` and fill in the PR or commit
  - update `.ai/rules/` for any behaviour that changed (see `rules/documentation.md`)
- A spec that makes a lasting design choice should also get a decision record in `.ai/decisions/`. The spec says what to build; the decision record says why, and it outlives the spec.

## Index

Keep this list in step with the files.

| # | Spec | Status |
| :--- | :--- | :--- |
| 0001 | `docs/` as shared reference for people and agents | done |
| 0002 | Reject bad and anonymous requests with 400 and 401, not 500 | draft |
| 0003 | Move the agent docs to `.ai/` and adapt the skills | done |
