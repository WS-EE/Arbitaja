# Recording points from external tools

Audience: automation authors (curl, Ansible, scripts) · Describes: `scoring/adapter/in/web/history/ScoringHistoryControllerV2`, `AddScoringHistoryRequest`, `ScoringHistoryEntryResponse`, `common/security/ApiKeyAuthenticationFilter`, `common/web/RequestErrorHandler`, `pam/adapter/in/web/apikey/ApiKeyControllerV2`, `RecordScoringHistoryService`, `ScoringCompetition.isActiveAt`, `ScoringCompetition.isScorePublished`, `ScoringExceptionHandler`, `PersonScoreHolds` · Checked against code: 2026-12-24

Outside tools such as curl, Ansible and test scripts use this endpoint, so the request and response shapes below are a contract. Changing them breaks those tools.

## The request

Send a JSON body and a personal API key to `POST /api/v2/scoring/history`. The server records the score **as the owner of the key**. The request does not start a browser session or change an existing session. A login cookie cannot replace the key.

The owner needs `RECORD_SCORING_RESULTS` in the competition. For example, assign `scorer` globally or `judge` in that competition. Competitors cannot record scores in their own competition. See [Getting an API key](#getting-an-api-key).

Header:

- `X-API-KEY`: your personal API key (it starts with `arb_`).
- `Content-Type: application/json`

Body (all fields required):

- `competition_id`
- `competitor_id`
- `criteria_id`
- `points`: a number from `0` up to the criterion's total points. Decimals are allowed.

Each request adds one record to the scoring history. The competitor's current score for that criterion is the **latest** record, not a sum, so send the competitor's full score for the criterion, not the points to add. To correct a mistake, send the right value again.

## Finding the IDs

- **In the admin panel:** open the competition under **Admin → Competitions → All competitions**. Its **Edit** page (the competition admin page) shows the IDs of its competitors and criteria on the Competitors and Criteria tabs.
- **From the API, without logging in:**
  - `GET /api/v2/competition?search=<name>` lists competitions with their `id`, times and `competitors` (each with an `id`).
  - `GET /api/v2/competition/<id>` returns one competition.
  - Criterion IDs need a login with `MANAGE_SCORING_CRITERIA`: `GET /api/v2/scoring/criteria/by-competition/<competition id>`.

## Responses

If publication finishes while the score request waits, the server returns HTTP 409. It does not record the score. Check the publication status before you send another request.

Errors have a JSON body `{"error": "...", "message": "..."}`. The `message` is written for people; scripts should act on the status code.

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
| `201 Created` | the score was recorded | (no error) The body is the new history entry. |
| `401 Unauthorized` | the `X-API-KEY` header is missing. A login session doesn't count: this endpoint takes only keys. | `A personal API key is required in the X-API-KEY header` |
| `401 Unauthorized` | the key is wrong, revoked or expired, the user was deleted, or the key belongs to a registered scoring agent | `The API key is unknown, revoked or expired` |
| `401 Unauthorized` | the key is a scoring agent's key ([scoring-agents.md](scoring-agents.md)) | `This path takes a personal API key, not an agent key` |
| `403 Forbidden` | the key is limited to another competition | `This API key is limited to competition <id>` |
| `403 Forbidden` | the key's user doesn't have `RECORD_SCORING_RESULTS` (any more) | `Missing permission RECORD_SCORING_RESULTS in competition <id>` |
| `400 Bad Request` | the points are below 0 or above the criterion's total | `Points given have to be between 0 and <total>` |
| `400 Bad Request` | the points are below 0, for a criterion without a total | `Points given can't be negative` |
| `400 Bad Request` | the competition isn't running (see below) | `Competition is not active` |
| `409 Conflict` | the competition is archived; the key stays, but is refused there | `Competition is archived` |
| `409 Conflict` | the competition's scores are published, even before its end time ([decision 0041](../../.ai/decisions/0041.accepted.published-scores-refuse-every-new-score.md)) | `Scores of competition '<name>' are published. Turn off Publish Scores before changing scores.` |
| `404 Not Found` | an ID doesn't exist | `Competition not found with id: <id>`, `Scoring criterion not found with id: <id>` or `Competitor not found with id: <id>` |
| `404 Not Found` | the criterion isn't part of that competition | `Scoring criterion <id> is not part of competition <id>` |
| `404 Not Found` | the competitor isn't in that competition | `Competitor <id> is not assigned to competition <id>` |
| `400 Bad Request` | the body isn't valid JSON | `The request body is not valid JSON` |
| `400 Bad Request` | a field has the wrong type, such as `"points": "ten"` | `Field 'points' has an invalid value` |
| `400 Bad Request` | a body field is missing or `null` | `<field>: must not be null` for each one, e.g. `competition_id: must not be null; points: must not be null` |

**Only the competition's criteria count.** A score is accepted only for a criterion linked to the competition. If a criterion is unlinked later, its scores stay in the history but no longer count, on the chart or in the table; linking it again brings them back.

**When a competition is running.** It is running from its start time to its end time, both included, by the server's clock. Before the start or after the end, every request gets `400 Competition is not active`. Scripts that run late can't backfill scores. Once its scores are published, every request gets `409` until someone who can edit the competition turns Publish Scores off, even while the competition is still running.

**Criteria with an automatic check.** A score you send for a criterion that a scoring agent checks **holds** it for that competitor: the agent's later outcomes record nothing there, until a judge chooses **Release to agent** on the competition page ([../judge/recording-points.md](../judge/recording-points.md#automatic-checks), [decision 0026](../../.ai/decisions/0026.accepted.a-persons-score-holds-a-checked-criterion.md)). The request and response don't change.

## Examples

The host (`arbitaja.ee` below) is the server's public address, the `VITE_APP_BASE_URL` it was built with. Use `https` if the server sits behind the SSL proxy.

### cURL

```bash
curl -X POST 'https://arbitaja.ee/api/v2/scoring/history' \
    -H "X-API-KEY: $ARBITAJA_API_KEY" \
    -H 'Content-Type: application/json' \
    -d '{"competition_id": 35, "competitor_id": 47, "criteria_id": 30, "points": 2}'
```

### Ansible

This goes in the tasks section of the playbook:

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

Keep the key out of the playbook: put `arbitaja_api_key` in Ansible Vault or pass it as an extra variable.

## Getting an API key

Every key belongs to one user and records scores as that user, so the scoring history shows who recorded each score.

- **Your own key:** log in, open your profile (`/userProfile`), and create a key under **API keys**. You need `RECORD_SCORING_RESULTS` (the global `scorer` role, or `judge` in a competition) to create one. A judge must limit the key to their competition.
- **A key for a script:** an admin with `MANAGE_API_KEYS` creates a user for the script, gives it the `scorer` role, turns off **Can log in with a password** on its user page, and creates the key there. The script account can't log in, but its keys work.

When you create a key:

- **Copy it at once.** The full key is shown only once; Arbitaja stores only a hash. Lists show its first characters (`arb_…`).
- **Name it** after what uses it, for example `Ansible network checks`.
- **Optionally limit it to one competition.** A limited key gets `403` in every other competition.
- **It expires.** The default lifetime is 90 days and the maximum 365, unless the server's settings say otherwise ([../operations/configuration.md](../operations/configuration.md)). An "expires soon" badge shows on the profile 14 days before. To rotate without downtime, create the new key, switch the script to it, then revoke the old one.

A key works only on this endpoint: it can't log in or call any other API. Revoke a key that may have leaked at once, on your profile or, for admins, under **Admin → Access → API keys**. A revoked or expired key stops working at once, and so does a key whose user loses `RECORD_SCORING_RESULTS` or is deleted.

By default, each user can have 10 active keys. The limit includes all personal keys and agent keys for that account. At the limit, the server refuses a new key (HTTP 409). Revoke an unused key or wait for a key to expire. Before you rotate a key, make sure that the account has room for the new key.

The server ignores the old shared `API_KEY` setting and logs a warning at startup if the setting is present.

## Removed endpoint

The old `POST /api/v1/competition/criteria/history/add?competition_id=...`, which took query or form parameters, has been removed. Scripts that used it must switch to the JSON request above.
