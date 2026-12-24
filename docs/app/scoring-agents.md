# Scoring agents: the agent API

Audience: automation authors, operators · Describes: `AgentApiControllerV2`, `ScoringAgentControllerV2`, `ScoringCheckSetupControllerV2`, `CheckRunControllerV2`, `ApiKeyAuthenticationFilter`, `GetAgentAssignmentService`, `ReportCheckOutcomesService`, `BuiltinAgentControllerV2`, `app/agent/` · Checked against code: 2026-12-24

A scoring agent runs checks and reports outcomes. Arbitaja uses the outcomes to calculate scores. All clients (for example, Ansible) can implement this API contract. See the [supplied agent](../../app/agent/) and [operating instructions](../operations/scoring-agent.md).

## How it fits together

```mermaid
---
title: A scoring agent in the competition network
---
graph TB
    subgraph Server["🏢 Arbitaja server"]
        direction TB
        Server_Spacer1[" "]
        Backend["🏗️ «api»<br/>backend<br/>/api/v2/scoring/agent/..."]
        Database["🗄️ «database server»<br/>postgresql: checks, runs, history"]
    end

    subgraph Network["🌐 «network»<br/>Competition network"]
        direction TB
        Network_Spacer1[" "]
        Agent["🤖 «service»<br/>Scoring agent<br/>SSH credentials stay here"]
        Jump7["🔗 Jump host<br/>jump-7.ws.ee"]
        Team7["🖥️ «virtual machine»<br/>Competitor 7: 10.0.0.10"]
    end

    Server_Spacer1 ~~~ Backend
    Network_Spacer1 ~~~ Agent

    %% The agent only connects out
    Agent -->|"HTTPS, agent key<br/>fetch the assignment, send outcomes"| Backend
    Agent -->|"ssh"| Jump7
    Jump7 -->|"ssh"| Team7
    Backend -.->|"«uses»"| Database

    classDef app fill:#f8f9fa,stroke:#01579b,stroke-width:3px
    classDef pg fill:#f8f9fa,stroke:#c92a2a,stroke-width:3px
    classDef tool fill:#f8f9fa,stroke:#ffcc02,stroke-width:2px
    classDef vm fill:#f8f9fa,stroke:#495057,stroke-width:2px
    classDef proxy fill:#f8f9fa,stroke:#20a39e,stroke-width:2px
    classDef spacer fill:none,stroke:none,color:transparent
    classDef group fill:none,stroke:#01579b,stroke-width:1px

    class Backend app
    class Database pg
    class Agent tool
    class Team7 vm
    class Jump7 proxy
    class Server_Spacer1,Network_Spacer1 spacer
    class Server,Network group
```

A standalone agent connects out from the competition network to Arbitaja's `/api/` over HTTPS and to targets over SSH. [The backend does not connect to that network](../../.ai/decisions/0025.accepted.outbound-only-scoring-agent.md). Only the [Server Built-in Agent](#the-server-built-in-agent) runs beside Arbitaja with [SSH credentials from the browser](../../.ai/decisions/0037.accepted.server-built-in-agent-holds-credentials-from-the-browser.md).

## Agent keys

Register the agent under **Agents** on `/competition-admin/<id>`. Only `MANAGE_SCORING_AGENTS` is necessary in the competition. An organizer can register agents without `RECORD_SCORING_RESULTS`. Copy the key immediately. Arbitaja shows it once.

- Send `X-API-KEY` with each request. [Agent keys](../../.ai/decisions/0020.accepted.two-kinds-of-api-keys.md) work only on `/api/v2/scoring/agent/**`. Personal keys work only on `POST /api/v2/scoring/history`. The wrong key type or a session alone gives `401`.
- Registration creates `agent-<competition id>-<agent name>` with `scorer` only in that competition. [Agent accounts](../security.md#the-api-keys) cannot use passwords or personal keys. A rename changes the account name and keeps the key. Role removal, agent deactivation or key revocation stops access immediately (`403` or `401`).
- Default expiry is 7 days after competition end. Use **New key** for a standalone agent. First use invalidates the previous key. At `API_KEY_MAX_ACTIVE_PER_USER`, manual renewal gives HTTP 409. The same limit applies to the built-in agent, with [recovery](../security.md#the-api-keys) for a missing or inactive key file.
- **Allowed addresses** restrict access to CIDR ranges. Other addresses get `403`. Allow the address from the reverse proxy (`X-Forwarded-For`, spec 0021). This is usually the public NAT or web proxy address. The private agent address can differ.
- Keep the key on the agent host away from competitors. Assignments can expose all checks, scripts and expected output in that competition.

## Get the assignment

Poll every 30 seconds.

```http
GET /api/v2/scoring/agent/assignment
X-API-KEY: arb_…
If-None-Match: "2f6c…"
```

The server returns `200` with the assignment and an `ETag`. If `If-None-Match` matches the revision, it returns `304`.

On a revision change, the agent discards queued checks. Active checks can finish. The server checks the [current assignment](#report-outcomes) before acceptance. The next round uses the new revision.

```json
{
  "revision": "2f6c0d9e5b1a4c7d8e9f0a1b2c3d4e5f",
  "server_time": "2026-12-12T10:00:00Z",
  "competition": {
    "id": 4,
    "start_time": "2026-12-12T08:00:00Z",
    "end_time": "2026-12-12T14:00:00Z",
    "agent_scoring_closed_at": null,
    "scores_published": false,
    "scoring_open": true
  },
  "agent": {"id": 1, "name": "agent-one", "round_interval_seconds": 120, "concurrency": 8},
  "scripts": [
    {"id": 3, "name": "team file", "interpreter": "bash", "body": "cat /etc/team\n", "sha256": "9b1f…"}
  ],
  "checks": [
    {
      "id": 1,
      "criterion_id": 5,
      "script_id": 3,
      "target_host": "web",
      "transport": "ssh",
      "match_rule": "exact",
      "timeout_seconds": 30,
      "args": null,
      "targets": [
        {
          "competitor_id": 2,
          "variables": {"team": "7"},
          "address": "10.0.0.10",
          "jump_address": "jump-7.ws.ee",
          "expected_output": "team7",
          "pattern": null
        }
      ]
    }
  ]
}
```

| Field | Meaning |
| :--- | :--- |
| `server_time` | Arbitaja clock. Use this time for rounds. |
| `competition.scoring_open` | True from the start until closure, even after the end time. An archive stops rounds. |
| `competition.scores_published` | If true, the server stores runs and leaves scores unchanged. |
| `agent.round_interval_seconds`, `agent.concurrency` | Delay between rounds (minimum 30 seconds) and maximum simultaneous checks |
| `checks[]` | Checks for this agent by [agent mode](../../.ai/decisions/0032.accepted.check-agent-modes-and-default-agent.md). `agent` selects the named agent. `competition_default` selects the competition default. `competitor_default` selects the competitor's agent or, if absent, the competition default. |
| `checks[].target_host` | Host name for SSH login lookup in the agent configuration. A `local` check without a host has `null`. |
| `checks[].transport` | `local` runs on the agent host with `ARB_TARGET` set. `ssh` requires a target and uses `jump_address` if present. |
| `checks[].match_rule` | [Match rule](#match-rules) for success |
| `targets[]` | Enrolled competitors for this check and agent with values for all placeholders. Setup identifies missing variables. The server omits incomplete targets. |
| `targets[].address`, `jump_address`, `expected_output` | Values for the competitor. Without a target host, `address` and `jump_address` are `null`. |
| `targets[].pattern` | RE2 pattern for `wildcard` and `regex`. Arbitaja escapes substituted values for literal matches. |

Assignments include competitor IDs and variables. They exclude names and email addresses.

### What a script gets

| Variable | Value |
| :--- | :--- |
| `ARB_TARGET` | Target address. Set but empty for a `local` check without a target host. |
| `ARB_COMPETITOR_ID` | Competitor ID |
| `ARB_VAR_<NAME>` | Competitor variable with an uppercase name (`ARB_VAR_TEAM`) |

On Linux, `pwsh` receives empty variables as empty strings. See [PowerShell on Linux](../operations/scoring-agent.md#powershell-on-linux).

Outside quotes, spaces, tabs and line breaks separate `args`. Outside quotes, a backslash keeps the next character in the argument. The agent does not expand variables. Use single quotes for literal text. Inside double quotes, only `\"` and `\\` use backslash escapes. Thus `"C:\Program Files\Example"` gives one argument with the two backslashes.

### Match rules

| Rule | Pass condition |
| :--- | :--- |
| `exit_code` | Exit status 0 |
| `exact` | Trimmed stdout equals `expected_output`. |
| `contains` | stdout contains `expected_output`. |
| `wildcard` | Trimmed stdout matches the full `pattern`. `*` matches any text and `?` one character. |
| `regex` | stdout without final line breaks matches `pattern` anywhere unless anchored. |

Matches are case-sensitive. Use `(?i)` in a `regex` to ignore case. Arbitaja rejects lookarounds and backreferences when you save a check because RE2 does not support them.

`contains` searches all stdout. It finds matches across and after the first 1 MiB. `exit_code` ignores output. For `exact`, `wildcard` and `regex`, limit stdout to 1 MiB (1,048,576 bytes). More causes `error` without a score change. Each rule reports up to 4096 bytes each of stdout and stderr.

## Report outcomes

```http
POST /api/v2/scoring/agent/outcomes
X-API-KEY: arb_…
Content-Type: application/json
```

```json
{
  "outcomes": [
    {
      "run_id": "5601eeb1-1f29-4399-a821-2912e2794f73",
      "check_id": 1,
      "competitor_id": 2,
      "started_at": "2026-12-12T10:00:01.250Z",
      "duration_ms": 412,
      "outcome": "pass",
      "stdout": "team7\n",
      "stderr": ""
    }
  ]
}
```

Send up to 100 outcomes in each request (`400` above this limit). Generate a UUID for each `run_id`. The server replaces NUL (U+0000) with U+FFFD in `stdout` and `stderr`. It stores a maximum of 4,096 UTF-8 bytes from each stream. It keeps only complete characters. The reported outcome stays the same.

JSON can increase request size. After HTTP 413, send smaller batches. Keep the order, `run_id` and output. After further failures, retry only outcomes without acknowledgment.

| Outcome | Condition | Points |
| :--- | :--- | :--- |
| `pass` | Match | Criterion `total_points` |
| `fail` | No match or script timeout | 0 |
| `error` | SSH connection or login failure, missing interpreter or stdout above the rule limit | No change |

See [child processes after local timeouts](../operations/scoring-agent.md#how-it-runs).

A `200` response gives one result for each outcome in request order.

```json
{"results": [{"run_id": "5601eeb1-…", "status": "recorded", "message": null}]}
```

| `status` | Meaning |
| :--- | :--- |
| `recorded` | Points changed. The server recorded a score. |
| `unchanged` | Same points, `error` or published scores. The server saves the run. For a replay or older run, the server returns this status with a message and keeps the stored run. |
| `held` | A judge holds this criterion for this competitor. The server saves only the run. |
| `refused` | No run or score. Reasons include a check outside this competition, another assigned agent, a manual or unlinked criterion or an absent enrollment. Other reasons include a future start, an archive or closed agent scoring. |

After a wait for a score, the server checks the assignment again. This includes the competition and competitor defaults. If the check now belongs to a different agent, the server returns `refused`. After the server locks the assignment, a change waits for the report.

A refusal affects only that outcome. The server keeps only the latest run for each check and competitor under **Checks**. **Score history** retains each recorded score's `stdout`, `stderr`, `run_id` and `started_at` after later runs.

## Errors

| Status | When |
| :--- | :--- |
| `401` | no key, an unknown, expired or revoked key, a personal key, or a login session |
| `403` | `This key belongs to no scoring agent of its competition`, `Scoring agent '<name>' is disabled`, `Scoring agent '<name>' doesn't accept calls from <address>`, or the agent's account lost `RECORD_SCORING_RESULTS` |
| `400` | a broken body, or more than 100 outcomes |
| `413` | the request exceeds the proxy's size limit. See [agent operation](../operations/scoring-agent.md#what-it-does). |

## When agents score

Agent scoring starts with the competition and continues after the end time for final checks. With `MANAGE_SCORING_AGENTS`, you can [close scoring](../../.ai/decisions/0028.accepted.agent-scoring-runs-until-closed.md) at or after the end time. You can also reopen closed scoring. Use **Agents** on the competition admin page for these actions.

After a wait for another score transaction, the server checks competition state again. Closure causes refusal. Publication permits run storage only.

**Set points**, a personal key, **Add score** or a correction [holds a checked criterion](../../.ai/decisions/0026.accepted.a-persons-score-holds-a-checked-criterion.md) for that competitor. If the personal score transaction gets the lock first, the concurrent agent request waits for that transaction to finish. For a valid outcome under that hold, the server returns `held`. Agent scoring for that criterion resumes after a judge selects [**Release to agent**](../judge/recording-points.md).

## Setup endpoints

The competition and admin pages use a login session for these paths under `/api/v2/scoring/competition/{competitionId}`.

| Endpoint | Key |
| :--- | :--- |
| `GET` `agents`, `target-hosts`, `scripts`, `checks`, `competitor-variables`, `check-runs` | `VIEW_SCORING_CHECKS` |
| `POST`/`PUT`/`DELETE` `target-hosts`, `scripts`, `checks`. `PUT competitor-variables/{competitorId}` | `MANAGE_SCORING_CHECKS` |
| `POST`/`PUT`/`DELETE` `agents`, `POST agents/{id}/key`, `PUT agents/{id}/default`, `PUT competitor-agents/{competitorId}`, `POST agent-scoring/close`, `POST agent-scoring/reopen` | `MANAGE_SCORING_AGENTS` |
| `PUT`/`DELETE` `competitor/{competitorId}/criteria/{criterionId}/hold` | `RECORD_SCORING_RESULTS` |

- A check uses an `agent_mode` from [the assignment table](#get-the-assignment). Supply `agent_id` only for `agent`.
- You can change `name`. If present, `competitor_ids` replaces the agent's competitor list.
- `PUT agents/{id}/default` sets the competition default. For a competitor, send `{"agent_id": 3}` or set `agent_id` to `null` for the competition default.
- The audit log records changes and includes each script's SHA-256.

## The Server Built-in Agent

Set `BUILTIN_AGENT_ENABLED` to `true` to add the [Server Built-in Agent](../operations/scoring-agent.md#server-built-in-agent) to each competition except archived or deleted competitions (spec 0042). Use the Compose `agent` profile to run it beside Arbitaja. `GET agents` shows `builtin: true`. The backend manages the key for `agent-<competition id>-builtin` on this API.

- Only **Make default** selects this agent as [default](../../.ai/decisions/0038.accepted.built-in-agent-is-never-default-by-itself.md). Decision 0038 specifies the first agent you register as the default. In practice, registration keeps an explicit built-in selection. With only the built-in agent, no default exists until selection. You cannot delete the default agent while other standalone agents exist.
- `DELETE agents/{id}`, a new `name`, `POST agents/{id}/key` and nonempty `allowed_addresses` give `409`. Another agent cannot use the name `builtin` (`409`). Run settings, enabled status, `competitor_ids` and **Make default** work as usual.

The SSH login and host key endpoints return `404` when the setting is off. Responses do not include secrets.

| Endpoint | Key |
| :--- | :--- |
| `GET`/`PUT /api/v2/scoring/builtin-agent` (host key checking, the default login and default jump login without secrets, the status), `PUT`/`DELETE /api/v2/scoring/builtin-agent/secret`, `PUT /api/v2/scoring/builtin-agent/competitions/{competitionId}` (body `{"use_server_logins": true}`) | `MANAGE_BUILTIN_AGENT` (global) |
| `GET`/`PUT …/competition/{competitionId}/builtin-agent/logins` (host key checking, the competition's logins, the login for each target host), `PUT`/`DELETE …/builtin-agent/secret` (body `{"host_id", "jump", "kind": "private_key" or "password", "value"}`), `GET`/`POST`/`DELETE …/builtin-agent/host-keys` | `MANAGE_SCORING_AGENTS` in the competition |

A request to forget a learned key applies only to the specified host and fingerprint. If the agent learns it again, send a new request.

Archived competitions reject changes (`409`).
