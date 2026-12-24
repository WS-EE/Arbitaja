# Scoring agents: the agent API

Audience: automation authors, operators · Describes: `AgentApiControllerV2`, `ScoringAgentControllerV2`, `ScoringCheckSetupControllerV2`, `CheckRunControllerV2`, `ApiKeyAuthenticationFilter`, `GetAgentAssignmentService`, `ReportCheckOutcomesService`, `BuiltinAgentControllerV2`, `app/agent/` · Checked against code: 2026-12-24

A **scoring agent** runs a competition's checks inside the competition network and reports the outcomes to Arbitaja, which turns them into scores. Arbitaja ships one agent ([`app/agent/`](../../app/agent/), how to run it: [operations/scoring-agent.md](../operations/scoring-agent.md)), but any program that follows this page can be an agent, for example an Ansible playbook.

This page is a contract: agents in competition networks depend on it.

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

The agent only connects out: to Arbitaja's `/api/` over HTTPS, and to targets over SSH. Arbitaja never connects into the competition network ([decision 0025](../../.ai/decisions/0025.accepted.outbound-only-scoring-agent.md)). The one exception to "Arbitaja never stores credentials for competitors' machines" is the [Server Built-in Agent](#the-server-built-in-agent), which runs next to Arbitaja with SSH logins set in the browser ([decision 0037](../../.ai/decisions/0037.accepted.server-built-in-agent-holds-credentials-from-the-browser.md)).

## Agent keys

An agent authenticates every request with its **agent key** in the `X-API-KEY` header. The key is created when someone with `MANAGE_SCORING_AGENTS` registers the agent on the competition admin page (**Agents** tab, `/competition-admin/<id>`), and shown once.

- An agent key works only on `/api/v2/scoring/agent/**`, and a personal key only on `POST /api/v2/scoring/history`. Either kind on the other's path gets `401`, and so does a login session ([decision 0020](../../.ai/decisions/0020.accepted.two-kinds-of-api-keys.md)).
- Registering creates a script account `agent-<competition id>-<agent name>` that can't log in with a password, with the `scorer` role in that competition only. Registering needs only `MANAGE_SCORING_AGENTS`, not `RECORD_SCORING_RESULTS` (organisers register agents but don't record points): the account can't log in and its key works only on this API. Renaming the agent renames the account; its key keeps working. Taking that role away, disabling the agent or revoking the key stops the agent at once (`403` or `401`).
- A registered agent cannot use personal keys. See [agent account limits](../security.md#the-api-keys).
- By default, the key expires 7 days after the competition ends. Select **New key** to renew a standalone agent key. The old key stops working when the agent first uses the new key. At the limit `API_KEY_MAX_ACTIVE_PER_USER`, manual renewal returns HTTP 409.
- The Server Built-in Agent uses the same limit. If the key file is missing or contains an inactive key, the server can replace a lost key at the limit. See [Key recovery](../security.md#the-api-keys).
- With **allowed addresses** (CIDR ranges) set, calls from other addresses get `403`. Arbitaja checks the client address its own reverse proxy reports (`X-Forwarded-For`, spec 0021): usually the competition network's public (NAT) address, or the web proxy's when the agent uses one. Allow that address, not the agent host's private one.
- The assignment holds every check, script and expected output of the competition. Keep the key on the agent host, out of competitors' reach.

## Get the assignment

When the assignment revision changes, the agent discards queued checks from the previous revision. A check in progress can finish. The server verifies the [current assignment](#report-outcomes) before it accepts the report. The next round uses the new assignment.

```http
GET /api/v2/scoring/agent/assignment
X-API-KEY: arb_…
If-None-Match: "2f6c…"
```

Answers `200` with the assignment and an `ETag`, or `304` when the assignment is unchanged since the `If-None-Match` value. Poll every 30 seconds.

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
| `server_time` | Arbitaja's clock. Run rounds by it, not by the agent host's clock. |
| `competition.scoring_open` | Rounds run now: the competition has started and agent scoring isn't closed (and it isn't archived). It stays true after the end time until someone closes agent scoring. |
| `competition.scores_published` | While true, outcomes are stored as runs but record no score. |
| `agent.round_interval_seconds`, `agent.concurrency` | Wait this long between rounds (at least 30); run at most this many checks at once. |
| `checks[]` | The checks this agent runs, by each check's agent mode ([decision 0032](../../.ai/decisions/0032.accepted.check-agent-modes-and-default-agent.md)): `agent` checks that name it; `competition_default` checks when it is the competition's default agent; `competitor_default` checks for the competitors whose own agent it is, and, when it is the default agent, for competitors without one. |
| `checks[].target_host` | The target host's name, for finding the SSH login in the agent's own configuration. `null` for a `local` check without a target host. |
| `checks[].transport` | `local`: run on the agent host with `ARB_TARGET` set. `ssh`: run on the target, through `jump_address` when set; always has a target host. |
| `checks[].match_rule` | `exit_code`, `exact`, `contains`, `wildcard` or `regex` (see [Match rules](#match-rules)). |
| `targets[]` | One entry per enrolled competitor this agent runs the check for whose variables fill every placeholder. A competitor missing a variable isn't sent; the check setup names the missing variable. |
| `targets[].address`, `jump_address`, `expected_output` | Already filled in for that competitor. `address` and `jump_address` are `null` without a target host. |
| `targets[].pattern` | For `wildcard` and `regex`: the RE2 pattern to match, with filled-in values escaped so they match literally. |

The assignment never holds competitors' names or emails, only their ids and variables.

### What a script gets

| Variable | Value |
| :--- | :--- |
| `ARB_TARGET` | the target's address; set but empty for a `local` check without a target host |
| `ARB_COMPETITOR_ID` | the competitor's id |
| `ARB_VAR_<NAME>` | each competitor variable, name in capitals (`ARB_VAR_TEAM`) |

On Linux, `pwsh` receives an empty variable as an empty string. See [PowerShell on Linux](../operations/scoring-agent.md#powershell-on-linux).

The agent splits `args` at spaces, tabs and line breaks outside quotation marks. A backslash outside quotation marks keeps the next character in the argument. The agent does not expand variables. Use single quotes for literal text. Inside double quotes, only `\"` and `\\` use the backslash as an escape. For example, `"C:\Program Files\Example"` gives the script one argument with both backslashes.

### Match rules

| Rule | Passes when |
| :--- | :--- |
| `exit_code` | the exit status is 0 |
| `exact` | the standard output, trimmed, equals `expected_output` |
| `contains` | the standard output contains `expected_output` |
| `wildcard` | the trimmed standard output matches `pattern` (anchored; `*` any text, `?` one character) |
| `regex` | the standard output, without its final line breaks, matches `pattern` anywhere unless anchored |

Matching is case-sensitive; a `regex` can turn that off with `(?i)`. RE2 has no lookarounds or backreferences, and Arbitaja refuses such a pattern when the check is saved.

The Arbitaja agent searches all stdout for `contains`, including text across or after the first 1 MiB. The `exit_code` rule uses only the exit status. For `exact`, `wildcard` and `regex`, keep stdout at or below 1 MiB (1,048,576 bytes). If stdout exceeds this limit, the agent reports `error` and the score stays the same. The report includes up to 4096 bytes of stdout and 4096 bytes of stderr, independent of the match rule.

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

At most 100 outcomes per request (`400` otherwise). The agent generates a UUID for `run_id`. Before storage, the server replaces each NUL (U+0000) in `stdout` and `stderr` with U+FFFD. It then limits each stream to 4,096 UTF-8 bytes without splitting a character. This does not change the outcome that the agent reported.

JSON encoding can increase the size of the request. If a proxy returns HTTP 413, send fewer outcomes per request. Keep the original order, `run_id` and output of each outcome. If a later request fails, retry only the outcomes that the server has not yet acknowledged.

| Outcome | When | Points |
| :--- | :--- | :--- |
| `pass` | the match rule holds | the criterion's `total_points` |
| `fail` | the match rule doesn't hold, or the script ran past its timeout | 0 |
| `error` | The SSH connection or login failed, the interpreter is missing or stdout exceeded the limit for the match rule. | The score stays the same. |

For local script timeouts in a container, see [how the agent collects terminated child processes](../operations/scoring-agent.md#how-it-runs).

The answer (`200`) has one result per outcome, in order:

```json
{"results": [{"run_id": "5601eeb1-…", "status": "recorded", "message": null}]}
```

| `status` | Meaning |
| :--- | :--- |
| `recorded` | a score was recorded: the points differ from the current score |
| `unchanged` | stored as the latest run, but no new score: the points are the same, the outcome is `error`, the scores are published, or the run is a replay or older than the stored one (the message says which) |
| `held` | a judge holds the criterion for this competitor; the run is stored, no score |
| `refused` | not accepted, with the reason: the check isn't in this competition or another agent runs it for this competitor, the criterion is manual or unlinked, the competitor isn't enrolled, the competition hasn't started, is archived, or agent scoring is closed |

If a report waits for a score, the server checks the assignment again after the wait. This includes the competition default and the competitor's default. If another agent now runs the check, the outcome is `refused`. The server saves no run or score for that outcome. If the server has already locked the assignment, a change waits until the report finishes.

Each outcome is accepted or refused on its own; the rest of the batch counts. Arbitaja keeps only the latest run per check and competitor, shown in the competition page's Checks tab. A score the run records keeps the stored `stdout`, `stderr`, `run_id` and `started_at`, so the Score history shows what the score was based on after later runs have replaced the run.

## Errors

| Status | When |
| :--- | :--- |
| `401` | no key, an unknown, expired or revoked key, a personal key, or a login session |
| `403` | `This key belongs to no scoring agent of its competition`, `Scoring agent '<name>' is disabled`, `Scoring agent '<name>' doesn't accept calls from <address>`, or the agent's account lost `RECORD_SCORING_RESULTS` |
| `400` | a broken body, or more than 100 outcomes |
| `413` | the request exceeds the proxy's size limit. See [agent operation](../operations/scoring-agent.md#what-it-does). |

## When agents score

The server checks the competition again after a report waits for another score transaction. If scoring has closed, the server refuses the outcome. If results are published, the server can keep the run without changing the score.

Agent scoring is open from the competition's start time until someone with `MANAGE_SCORING_AGENTS` closes it on the competition admin page (Agents tab), also after the end time, so final marking can finish ([decision 0028](../../.ai/decisions/0028.accepted.agent-scoring-runs-until-closed.md)). Closing is possible from the end time on, and can be undone. While the scores are published, outcomes record nothing.

A score a person records for a checked criterion (Set points, a personal-key score, Add score, a correction) **holds** it: agent outcomes record nothing there until a judge chooses **Release to agent** ([decision 0026](../../.ai/decisions/0026.accepted.a-persons-score-holds-a-checked-criterion.md)). An outcome that arrives while such a score is being saved waits for it and answers `held`, so it never overwrites a score recorded at the same moment. See [judge/recording-points.md](../judge/recording-points.md).

## Setup endpoints

The competition page and the competition admin page use these, with a login session; they are listed for completeness. All are under `/api/v2/scoring/competition/{competitionId}`.

| Endpoint | Key |
| :--- | :--- |
| `GET` `agents`, `target-hosts`, `scripts`, `checks`, `competitor-variables`, `check-runs` | `VIEW_SCORING_CHECKS` |
| `POST`/`PUT`/`DELETE` `target-hosts`, `scripts`, `checks` (a check's `agent_mode` is `competitor_default`, `competition_default` or `agent`, and `agent_id` is given only with `agent`); `PUT competitor-variables/{competitorId}` | `MANAGE_SCORING_CHECKS` |
| `POST`/`PUT`/`DELETE` `agents` (`name` may change; `competitor_ids`, when given, replaces the competitors whose own agent it is), `POST agents/{id}/key`, `PUT agents/{id}/default` (makes it the default agent), `PUT competitor-agents/{competitorId}` (body `{"agent_id": 3}`, `null` for the default agent), `POST agent-scoring/close`, `POST agent-scoring/reopen` | `MANAGE_SCORING_AGENTS` |
| `PUT`/`DELETE` `competitor/{competitorId}/criteria/{criterionId}/hold` | `RECORD_SCORING_RESULTS` |

All of them are in the audit log; scripts with their SHA-256.

## The Server Built-in Agent

With `BUILTIN_AGENT_ENABLED` on, every competition that isn't archived or deleted has one more agent, **Server Built-in Agent** (`builtin: true` in `GET agents`, account `agent-<competition id>-builtin`), which the Compose stack runs next to Arbitaja (spec 0042, [operations/scoring-agent.md](../operations/scoring-agent.md#server-built-in-agent)). It speaks this API like any agent, with a key the backend manages.

- It is **never the default agent by itself** ([decision 0038](../../.ai/decisions/0038.accepted.built-in-agent-is-never-default-by-itself.md)): the first agent a person registers becomes the default, and a competition with only the built-in agent has no default until someone chooses **Make default**. The default agent can't be deleted while other agents that aren't built-in exist.
- Refused for it with `409`: `DELETE agents/{id}`, a new `name`, `POST agents/{id}/key`, and non-empty `allowed_addresses`. Its run settings, enabled, `competitor_ids` and **Make default** work as for any agent. `builtin` is refused as another agent's name (`409`).

Its SSH logins and host keys have their own endpoints (all answer `404` while the setting is off; secrets are write-only, never returned):

| Endpoint | Key |
| :--- | :--- |
| `GET`/`PUT /api/v2/scoring/builtin-agent` (host key checking, the default login and default jump login without secrets, the status), `PUT`/`DELETE /api/v2/scoring/builtin-agent/secret`, `PUT /api/v2/scoring/builtin-agent/competitions/{competitionId}` (body `{"use_server_logins": true}`) | `MANAGE_BUILTIN_AGENT` (global) |
| `GET`/`PUT …/competition/{competitionId}/builtin-agent/logins` (host key checking, the competition's logins, the login used per target host), `PUT`/`DELETE …/builtin-agent/secret` (body `{"host_id", "jump", "kind": "private_key" or "password", "value"}`), `GET`/`POST`/`DELETE …/builtin-agent/host-keys` | `MANAGE_SCORING_AGENTS` in the competition |

A request to forget a learned host key applies only to the specified host and fingerprint. If the agent learns that key again, send another request to forget it.

Changes are refused (`409`) while the competition is archived.
