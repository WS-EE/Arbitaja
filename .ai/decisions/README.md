# Decision records

Each record gives a choice, its reason and the risk of a change. Read it to prevent accidental changes.

## File names carry the status

Use `NNNN.status.short-name.md`, for example `0003.accepted.deletes-refuse-when-in-use.md`. Keep the status out of the text.

| Status | When to read the record |
| :--- | :--- |
| `accepted` | Before any change in its area. The decision applies. |
| `proposed` | At the user's request. The user has yet to decide. |
| `superseded` | For history only. The header identifies the replacement. |

## Folders: active and inactive

Keep `accepted` and `proposed` records in `.ai/decisions/`. Keep all `superseded` records, and only those, in `.ai/decisions/inactive/` (`decisions/0022.*`).

For a partial replacement, keep the record `accepted` in the main folder. Add `Partly superseded by: NNNN` to the header. Identify the part that changed. Move the record only when no part applies.

Use the number (`decisions/0003.*`) for references. Look in the two folders. To list applicable decisions, run `ls .ai/decisions/*.accepted.*`.

These commands must give no output.

```bash
ls .ai/decisions/*.superseded.* 2>/dev/null
ls .ai/decisions/inactive/ | grep -v '\.superseded\.'
```

## Rules

Record choices that others could reverse without the reason (unusual behavior, safeguards, trade-offs or external limits). Omit routine code choices. Copy `_template.md`. Do not reuse a number. Link from the applicable rule (`see decisions/NNNN.*`).

If a change conflicts with an accepted decision, stop. Tell the user what the decision protects, why and what can fail. Get approval first (see `rules/documentation.md`). Keep the original decision intact. To reverse it, follow these steps.

1. Write a new `accepted` record. Put `Supersedes: NNNN` in the header. Give the change, reason and user acceptance of the risk.
2. Change `.accepted.` to `.superseded.` in the previous filename. Move it to `inactive/` with `git mv` in the same commit. Add `Superseded by: NNNN` to its header.
3. Update the index and all rules that refer to the previous number.

## Index

| # | Decision | Status |
| :--- | :--- | :--- |
| 0001 | Path-specific rules in `.claude/` | superseded by 0009 |
| 0002 | Hexagonal backend modules only | accepted |
| 0003 | HTTP 409 for dependent rows prevents cascade deletes | superseded by 0024 |
| 0004 | Deletion protection for `user` and assigned roles | superseded by 0010 |
| 0005 | JSON 401 for anonymous API requests without a redirect | accepted |
| 0006 | One component for plain text alerts | accepted |
| 0007 | `competitor_id` in dashboard entries | accepted |
| 0008 | Shared facts in `docs/` with links from rules | accepted |
| 0009 | Agent documentation in `.ai/` with links in `.claude/` | accepted |
| 0010 | `is_system` flag and deletion protection for assigned roles | accepted |
| 0011 | NIST RBAC with permissions in code | accepted |
| 0012 | Personal keys replace `API_KEY` only for scores | superseded by 0020 |
| 0013 | Competition roles and the rule against judging your own competition | accepted (organiser part superseded by 0023, deletion with scores by 0024 and 0027) |
| 0014 | Role inheritance by assignment scope and direct admin keys | accepted (organiser part superseded by 0023) |
| 0015 | Session switches only for dynamic role sets | accepted |
| 0016 | Account changes require all permissions of the other user | superseded by 0040 |
| 0017 | Personal data and email checks to match users and competitors | superseded by 0035 |
| 0018 | Spec completion on the work branch | accepted |
| 0019 | Production defaults and login limits by account and client address | accepted |
| 0020 | Separate endpoints for personal and agent keys | accepted (revoking others' keys partly superseded by 0040) |
| 0021 | Free licenses, current versions and fixed image tags | accepted |
| 0022 | Historical records in `inactive/` | accepted |
| 0023 | Organizers can manage and view their competitions but cannot score, correct or delete scores | accepted |
| 0024 | Append-only corrections and locked, reversible score deletion | accepted |
| 0025 | Outbound agent connections only, no backend access to competition networks | accepted (host key part superseded by 0029; built-in agent part by 0037) |
| 0026 | Human scores prevent automatic replacement on checked criteria | accepted |
| 0027 | Daily purge after the recovery period for deleted scores and competitions | accepted |
| 0028 | Agent scoring until manual closure, including after the end time, with a pause during publication | accepted |
| 0029 | Configurable host key checks with initial trust by default | accepted |
| 0030 | Check agent, then competitor agent, then first competition agent | superseded by 0032 |
| 0031 | Competition admin access by scope without the admin panel | accepted |
| 0032 | Agent selection for each check and a competition default | accepted (default-agent rule partly superseded by 0038) |
| 0033 | `MANAGE_SCORING_AGENTS` for registration without `scorer` keys | accepted |
| 0034 | Dependabot version policy and JDK images with the Maven wrapper | accepted |
| 0035 | Explicit user links and protection of competitor data in published competitions | accepted |
| 0036 | Small entry files and separate decision records for reasons | accepted |
| 0037 | Server Built-in Agent with browser input and SSH credentials only on its volume | accepted (capability list superseded by 0044) |
| 0038 | Built-in agent in all competitions, default only by selection | accepted |
| 0039 | No change to your own email while it identifies you as a competitor | accepted |
| 0040 | Changes to another account, roles or keys need all permissions the user would lose | accepted |
| 0041 | Publication blocks all new scores | accepted |
| 0042 | Separate purge transactions and shared ports for immediate competition deletion | accepted |
| 0043 | Criterion maximum covers all scores that can count again | accepted |
| 0044 | Five Linux capabilities for the built-in agent | accepted |
| 0045 | Dynamic limits with all session role switches off | accepted |
| 0046 | Agent container init process collects terminated children | accepted |
| 0047 | Rules by area and advisory token budgets | accepted |
