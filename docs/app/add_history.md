# Recording points from external tools

Audience: automation authors (curl, Ansible, scripts) · Describes: `scoring/adapter/in/web/history/ScoringHistoryControllerV2`, `AddScoringHistoryRequest`, `ScoringHistoryEntryResponse`, `common/security/ApiKeyAuthenticationFilter`, `common/web/RequestErrorHandler`, `pam/adapter/in/web/apikey/ApiKeyControllerV2`, `RecordScoringHistoryService`, `ScoringCompetition.isActiveAt`, `ScoringCompetition.isScorePublished`, `ScoringExceptionHandler`, `PersonScoreHolds` · Checked against code: 2026-12-24

curl, Ansible and test scripts depend on this API contract. Changes to the request or response formats can break them.

## The request

Send JSON to `POST /api/v2/scoring/history` with a [personal API key](#getting-an-api-key). Arbitaja records the score for the key owner. The request does not create or change a browser session. A login cookie cannot replace the key.

The owner must have `RECORD_SCORING_RESULTS` in the competition, for example through global `scorer` or competition `judge`. Competitors cannot score their own competition.

| Required input | Value |
| :--- | :--- |
| `X-API-KEY` header | Personal key with prefix `arb_` |
| Content type | `Content-Type: application/json` |
| JSON IDs | `competition_id`, `competitor_id`, `criteria_id` |
| `points` | Number from `0` to the criterion maximum. Decimals are permitted |

Each request adds a history entry. Only the **latest** score for each competitor and criterion counts. Send the full score. To correct a mistake, send the correct total.

## Finding the IDs

- In **Admin → Competitions → All competitions**, open **Edit**. The **Competitors** and **Criteria** tabs show IDs.
- Without a login, `GET /api/v2/competition?search=<name>` lists competitions with `id`, times and `competitors` (each with an `id`). `GET /api/v2/competition/<id>` returns one competition.
- For criterion IDs, log in with `MANAGE_SCORING_CRITERIA`. Use `GET /api/v2/scoring/criteria/by-competition/<competition id>`.

## Responses

Use the status code in scripts. The JSON error body `{"error": "...", "message": "..."}` includes a `message` for people.

Between the competition and criterion checks below, the server checks the archive status and then publication. Each can cause HTTP 409. If publication finishes first, the server rejects the pending score. Check publication before you retry.

```mermaid
---
title: Checks on POST /api/v2/scoring/history, in order
---
graph TB
    Request["🤖 «service»<br/>Script sends JSON + X-API-KEY"]
    Key["🔧 X-API-KEY an active key?"]
    Fields["🔧 All four fields present?"]
    Limit["🔧 Key not limited to another competition?"]
    Allowed["🔐 Key's user may record here?"]
    Competition["🗄️ Competition exists?"]
    Criterion["🗄️ Criterion exists?"]
    Linked["🗄️ Criterion part of the competition?"]
    Points["🔧 0 ≤ points ≤ total points?"]
    Competitor["🗄️ Competitor exists?"]
    Enrolled["🗄️ Competitor in the competition?"]
    Running["🔧 Competition running now?"]
    Created["💾 201 Created<br/>history entry added"]
    E401["401 key missing / unknown / revoked / expired"]
    E400F["400 missing field: must not be null"]
    E403["403 Forbidden"]
    E404["404 … not found"]
    E400["400 Points / not active"]

    Request --> Key
    Key -->|"yes"| Fields
    Key -->|"no"| E401
    Fields -->|"yes"| Limit
    Fields -->|"no"| E400F
    Limit -->|"yes"| Allowed
    Limit -->|"no"| E403
    Allowed -->|"yes"| Competition
    Allowed -->|"no"| E403
    Competition -->|"yes"| Criterion
    Competition -->|"no"| E404
    Criterion -->|"yes"| Linked
    Criterion -->|"no"| E404
    Linked -->|"yes"| Points
    Linked -->|"no"| E404
    Points -->|"yes"| Competitor
    Points -->|"no"| E400
    Competitor -->|"yes"| Enrolled
    Competitor -->|"no"| E404
    Enrolled -->|"yes"| Running
    Enrolled -->|"no"| E404
    Running -->|"yes"| Created
    Running -->|"no"| E400

    classDef check fill:#f8f9fa,stroke:#495057,stroke-width:2px
    classDef ok fill:#e8f5e9,stroke:#2e7d32,stroke-width:3px,color:#111111
    classDef err fill:#fff3e0,stroke:#ef6c00,stroke-width:2px,color:#111111
    classDef tool fill:#f8f9fa,stroke:#ffcc02,stroke-width:2px

    class Key,Fields,Limit,Allowed,Competition,Criterion,Linked,Points,Competitor,Enrolled,Running check
    class Created ok
    class E401,E400F,E403,E404,E400 err
    class Request tool
```

| Status | When | `message` |
| :--- | :--- | :--- |
| `201 Created` | Success | The body contains the new history entry. |
| `401 Unauthorized` | Missing `X-API-KEY` header | `A personal API key is required in the X-API-KEY header` |
| `401 Unauthorized` | Invalid, revoked or expired key, deleted user or personal key on a registered agent account | `The API key is unknown, revoked or expired` |
| `401 Unauthorized` | [Agent key](scoring-agents.md) | `This path takes a personal API key, not an agent key` |
| `403 Forbidden` | Key for another competition | `This API key is limited to competition <id>` |
| `403 Forbidden` | Owner lacks `RECORD_SCORING_RESULTS` | `Missing permission RECORD_SCORING_RESULTS in competition <id>` |
| `400 Bad Request` | Points below 0 or above the maximum | `Points given have to be between 0 and <total>` |
| `400 Bad Request` | Negative points without a maximum | `Points given can't be negative` |
| `400 Bad Request` | Outside competition times | `Competition is not active` |
| `409 Conflict` | Archived competition. The archive blocks the key here but does not revoke it. | `Competition is archived` |
| `409 Conflict` | [Published scores](../../.ai/decisions/0041.accepted.published-scores-refuse-every-new-score.md), even before the end | `Scores of competition '<name>' are published. Turn off Publish Scores before changing scores.` |
| `404 Not Found` | Unknown ID | `Competition not found with id: <id>`, `Scoring criterion not found with id: <id>` or `Competitor not found with id: <id>` |
| `404 Not Found` | Unlinked criterion | `Scoring criterion <id> is not part of competition <id>` |
| `404 Not Found` | Competitor outside the competition | `Competitor <id> is not assigned to competition <id>` |
| `400 Bad Request` | Invalid JSON | `The request body is not valid JSON` |
| `400 Bad Request` | Incorrect type, such as `"points": "ten"` | `Field 'points' has an invalid value` |
| `400 Bad Request` | Missing or `null` field | `<field>: must not be null` for each, for example `competition_id: must not be null; points: must not be null` |

- **Criteria.** The server accepts only linked criteria. If you remove a link, history stays intact. The chart and table exclude those scores until you restore the link.
- **Time.** The start and end times on the server clock are inclusive. Earlier or later submissions get `400 Competition is not active`. Scripts cannot add scores retroactively. Publication blocks scores (`409`) until an authorized editor turns off **Publish Scores**.
- **Automatic checks.** A personal score [holds the criterion](../../.ai/decisions/0026.accepted.a-persons-score-holds-a-checked-criterion.md) for that competitor. Agent outcomes cannot change it until a judge selects [**Release to agent**](../judge/recording-points.md#automatic-checks). The request and response stay the same.

## Examples

Use the public host from `VITE_APP_BASE_URL` (`arbitaja.ee` below). Use `https` behind the SSL proxy.

### cURL

```bash
curl -X POST 'https://arbitaja.ee/api/v2/scoring/history' \
    -H "X-API-KEY: $ARBITAJA_API_KEY" \
    -H 'Content-Type: application/json' \
    -d '{"competition_id": 35, "competitor_id": 47, "criteria_id": 30, "points": 2}'
```

### Ansible

Add this task to the playbook.

```yaml
- name: Add competition criteria history
  ansible.builtin.uri:
    url: "https://arbitaja.ee/api/v2/scoring/history"
    method: POST
    headers:
      X-API-KEY: "{{ arbitaja_api_key }}"
    body:
      competition_id: 35
      competitor_id: 47
      criteria_id: 30
      points: 2
    body_format: json
    status_code: 201
    return_content: yes
  delegate_to: localhost
```

Keep the key outside the playbook. Store `arbitaja_api_key` in Ansible Vault or supply it as an extra variable.

## Getting an API key

- **Your key.** Log in. Open your profile (`/userProfile`). Create a key under **API keys**. You must have `RECORD_SCORING_RESULTS`. A competition judge must limit the key to that competition.
- **Script account.** An administrator with `MANAGE_API_KEYS` creates the user and assigns `scorer`. On the user page, turn off **Can log in with a password**. Create the key there. The account can use keys without password login.

Name the key for its use, for example `Ansible network checks`. If necessary, limit the key to one competition. Other competitions then return `403`. **Copy the key immediately.** Arbitaja shows it once and stores its hash and display prefix (`arb_…`).

The [default settings](../operations/configuration.md#api-key-limits) give keys a lifetime of 90 days and a maximum of 365 days. The profile shows “expires soon” 14 days before expiry. The default limit of 10 active keys for each account includes personal and agent keys. At the limit (HTTP 409), revoke an unused key or wait for expiry.

To rotate without interruption, make sure that the account permits another key. Create the replacement. Switch the script to it. Revoke the previous key.

A personal key works only here. It cannot log in. If you suspect a key leak, revoke it immediately on your profile or as administrator under **Admin → Access → API keys**. Expiry, revocation, user deletion or loss of `RECORD_SCORING_RESULTS` stops access immediately.

If `API_KEY` is set, the server logs a warning at startup and ignores the shared key.

## Removed endpoint

The server no longer has the endpoint `POST /api/v1/competition/criteria/history/add?competition_id=...`. Switch scripts from query or form parameters to the JSON request above.
