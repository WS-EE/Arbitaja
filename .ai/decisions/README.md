# Decision records

Why the project is the way it is. Each record states a decision, the reason for it, and **what breaks if it is changed**. A later agent, or person, can then change it knowingly instead of undoing it by accident.

## File names carry the status

`NNNN.status.short-name.md`, for example `0003.accepted.deletes-refuse-when-in-use.md`. The status in the name is the only place the status lives; don't repeat it inside the file.

| Status | Does it apply? | Read it when |
| :--- | :--- | :--- |
| `accepted` | **Yes.** It describes how things must be now. | You change anything in its area. |
| `proposed` | Not yet. It is waiting for the user's decision. | The user asks about it. |
| `superseded` | **No.** It is history, replaced by the record named in its header. Always in `inactive/`. | You need to know why something used to be different. |

## Folders: active and inactive

- **`.ai/decisions/`** holds the records that apply or wait for a decision: `accepted` and `proposed`.
- **`.ai/decisions/inactive/`** holds the `superseded` records. They are history: read one only to learn why something used to be different (`decisions/0022.*`).

Every `superseded` record is in `inactive/`, without exception, and every record in `inactive/` is `superseded`. A record that a newer one replaces only **in part** stays `accepted` in the main folder; add `Partly superseded by: NNNN` to its header and say which part. It moves once nothing of it applies any more.

References use the number only (`decisions/0003.*`), so they stay valid in either folder; look in both.

Check that nothing is in the wrong folder (both commands print nothing):

```bash
ls .ai/decisions/*.superseded.* 2>/dev/null
ls .ai/decisions/inactive/ | grep -v '\.superseded\.'
```

To see what applies: `ls .ai/decisions/*.accepted.*`

Refer to a record by its number (`decisions/0003.*`), not its full name, so references survive status changes.

## Rules

- Before changing behaviour covered by an `accepted` record, read it. If your change goes against it, tell the user what the decision protects and the risk the record names, and get their agreement first (see `rules/documentation.md`).
- Records are not rewritten to fit a new direction. To reverse one:
  1. Write a new `accepted` record that says what changed, why, and that the user accepted the risk, with `Supersedes: NNNN` in its header.
  2. Rename the old file from `.accepted.` to `.superseded.`, move it to `inactive/` (`git mv`), and add `Superseded by: NNNN` to its header.
  3. Update the index below and any rule that refers to the old number.
- Write a record when a choice between real alternatives would be easy to undo without knowing the reason: deliberate "odd" behaviour, safety checks, accepted trade-offs, outside constraints. Routine code choices don't need one.
- Link the record from the rule that describes the behaviour: `(see decisions/NNNN.*)`.
- Numbers are never reused. Copy `_template.md` to start one.

## Index

| # | Decision | Status |
| :--- | :--- | :--- |
| 0001 | Docs live in `.claude/`, split into path-scoped rules | superseded by 0009 |
| 0002 | The hexagonal modules are the only backend | accepted |
| 0003 | Deletes refuse with 409 instead of cascading | superseded by 0024 |
| 0004 | The `user` role and roles in use can't be deleted | superseded by 0010 |
| 0005 | Unauthenticated API calls get a JSON 401, not a redirect | accepted |
| 0006 | Alerts are plain text and shown by one app-wide component | accepted |
| 0007 | Dashboard entries carry `competitor_id` | accepted |
| 0008 | `docs/` holds the reference facts, and agent rules link to it | accepted |
| 0009 | Agent docs live in `.ai/`, and `.claude/` only links to them | accepted |
| 0010 | System roles are marked with `is_system`, and roles in use can't be deleted | accepted |
| 0011 | Access control follows the NIST RBAC model, and permissions are defined by the code | accepted |
| 0012 | Personal API keys replace the shared `API_KEY`, and only on the score endpoint | superseded by 0020 |
| 0013 | Roles can be limited to one competition, and competitors never judge their own | accepted (organiser part superseded by 0023, deletion with scores by 0024 and 0027) |
| 0014 | Role inheritance follows the assignment's scope, and admin keeps its own keys | accepted (organiser part superseded by 0023) |
| 0015 | Sessions switch only roles in dynamic separation-of-duties sets | accepted |
| 0016 | Changing another user's account needs every permission they hold | superseded by 0040 |
| 0017 | Users and competitors are matched by personal data, with email as the guard | superseded by 0035 |
| 0018 | A spec is marked done on the branch where it is finished | accepted |
| 0019 | The backend assumes production, and limits logins per account and real client address | accepted |
| 0020 | API keys come in two kinds, personal score keys and agent keys, each on its own endpoints | accepted (revoking others' keys partly superseded by 0040) |
| 0021 | Dependencies stay on free licences and current versions, with pinned images | accepted |
| 0022 | Done and dropped specs, and superseded decisions, live in `inactive/` folders | accepted |
| 0023 | Organisers run and view their competition but don't record, correct or delete scores | accepted |
| 0024 | Scores can be corrected and deleted, through an append-only, locked and restorable lifecycle | accepted |
| 0025 | Scoring agents only connect out, and the backend never reaches into competition networks | accepted (host key part superseded by 0029; built-in agent part by 0037) |
| 0026 | A score recorded by a person holds a checked criterion, so the agent never overwrites it | accepted |
| 0027 | Deleted scores and competitions are kept, restorable, until a daily purge after a retention period | accepted |
| 0028 | Agent scoring runs past the end time until closed by hand, and stops while scores are published | accepted |
| 0029 | The agent's host key checking is configurable, and trusts a host's first key by default | accepted |
| 0030 | A check's own agent wins; otherwise each competitor's own agent, then the competition's first agent | superseded by 0032 |
| 0031 | Organisers open a competition admin page with a scopable key, not the admin panel | accepted |
| 0032 | Each check says how its agent is picked, and a competition has a chosen default agent | accepted (default-agent rule partly superseded by 0038) |
| 0033 | Registering a scoring agent needs `MANAGE_SCORING_AGENTS`, not the keys of `scorer` | accepted |
| 0034 | Dependabot follows our version policy; backend images build on the JDK image with the Maven wrapper | accepted |
| 0035 | Competitors link to users explicitly and keep their data in published competitions | accepted |
| 0036 | Always-loaded agent docs stay small; reasons live in decision records | accepted |
| 0037 | The Server Built-in Agent runs on the Arbitaja server, with SSH credentials entered in the browser and kept only on its volume | accepted (capability list superseded by 0044) |
| 0038 | The Server Built-in Agent is in every competition, but never becomes the default agent by itself | accepted |
| 0039 | You can't change your own email while it makes you a competitor | accepted |
| 0040 | Acting on another user's account, roles or keys needs every permission they would lose | accepted |
| 0041 | Published scores refuse every new score, from people as from agents | accepted |
| 0042 | The purge removes each deleted competition in its own transaction, and a competition is deleted outright through the purge's ports | accepted |
| 0043 | The criterion maximum must cover each score that can count again | accepted |
| 0044 | The built-in agent needs five Linux capabilities | accepted |
| 0045 | A session must satisfy dynamic role limits with all role switches off | accepted |
| 0046 | An init process collects terminated children in the agent container | accepted |
