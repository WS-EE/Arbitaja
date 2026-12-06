# Recording points from external tools

Audience: automation authors (curl, Ansible, scripts) · Describes: `scoring/adapter/in/web/history/ScoringHistoryControllerV2`, `AddScoringHistoryRequest`, `ScoringHistoryEntryResponse`, `scoring/adapter/in/web/security/ApiKeyFilter`, `RecordScoringHistoryService`, `ScoringCompetition.isActiveAt`, `ScoringExceptionHandler` · Checked against code: 2026-12-06

Outside tools such as curl, Ansible and test scripts use this endpoint, so the request and response shapes below are a contract. Changing them breaks those tools.

## The request

`POST /api/v2/scoring/history` with a JSON body and the API key header. No login is needed.

Header:

- `X-API-KEY`: the `API_KEY` value from the server's `.env` file.
- `Content-Type: application/json`

Body (all fields required):

- `competition_id`
- `competitor_id`
- `criteria_id`
- `points`: a number from `0` up to the criterion's total points. Decimals are allowed.

Each request adds one record to the scoring history. The competitor's current score for that criterion is the **latest** record, not a sum, so send the competitor's full score for the criterion, not the points to add. To correct a mistake, send the right value again.

## Finding the IDs

- **In the admin panel:** open the competition under **Admin → Competitions**. The edit pages show the IDs of its competitors and criteria.
- **From the API, without logging in:**
  - `GET /api/v2/competition?search=<name>` lists competitions with their `id`, times and `competitors` (each with an `id`).
  - `GET /api/v2/competition/<id>` returns one competition.
  - Criterion IDs need a login with `MANAGE_SCORING_CRITERIA`: `GET /api/v2/scoring/criteria/by-competition/<competition id>`.

## Responses

Errors have a JSON body `{"error": "...", "message": "..."}`. The `message` is written for people; scripts should act on the status code.

```mermaid
---
title: Checks on POST /api/v2/scoring/history, in order
---
graph TB
    Request["🤖 «service»<br/>Script sends JSON + X-API-KEY"]
    Key["🔧 X-API-KEY correct?"]
    Fields["🔧 All four fields present?"]
    Competition["🗄️ Competition exists?"]
    Criterion["🗄️ Criterion exists?"]
    Points["🔧 0 ≤ points ≤ total points?"]
    Competitor["🗄️ Competitor exists?"]
    Enrolled["🗄️ Competitor in the competition?"]
    Running["🔧 Competition running now?"]
    Created["💾 201 Created<br/>history entry added"]
    E401["401 Authentication required"]
    E500["500 (known bug, should be 400)"]
    E404["404 … not found"]
    E400["400 Points / not active"]

    Request --> Key
    Key -->|"yes"| Fields
    Key -->|"no"| E401
    Fields -->|"yes"| Competition
    Fields -->|"no"| E500
    Competition -->|"yes"| Criterion
    Competition -->|"no"| E404
    Criterion -->|"yes"| Points
    Criterion -->|"no"| E404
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

    class Key,Fields,Competition,Criterion,Points,Competitor,Enrolled,Running check
    class Created ok
    class E401,E500,E404,E400 err
    class Request tool
```

| Status | When | `message` |
| :--- | :--- | :--- |
| `201 Created` | the score was recorded | (no error) The body is the new history entry. |
| `401 Unauthorized` | the `X-API-KEY` header is missing or wrong | `Authentication required` |
| `400 Bad Request` | the points are below 0 or above the criterion's total | `Points given have to be between 0 and <total>` |
| `400 Bad Request` | the competition isn't running (see below) | `Competition is not active` |
| `404 Not Found` | an ID doesn't exist | `Competition not found with id: <id>`, `Scoring criterion not found with id: <id>` or `Competitor not found with id: <id>` |
| `404 Not Found` | the competitor isn't in that competition | `Competitor <id> is not assigned to competition <id>` |
| `500 Internal Server Error` | a body field is missing or `null` | `An unexpected error occurred`. This is a known bug; it should be a `400`. See `.ai/specs/0002.*`. |

**What is not checked.** Two gaps are tracked in `.ai/specs/0002.*`:

- the criterion doesn't have to be linked to the competition, so a score for another competition's criterion is accepted
- a criterion without total points skips the range check, so negative points are accepted

**When a competition is running.** It is running from its start time to its end time, both included, by the server's clock. Before the start or after the end, every request gets `400 Competition is not active`. Scripts that run late can't backfill scores.

## Examples

The host (`arbitaja.ee` below) is the server's public address, the `VITE_APP_BASE_URL` it was built with. Use `https` if the server sits behind the SSL proxy.

### cURL

```bash
curl -X POST 'https://arbitaja.ee/api/v2/scoring/history' \
    -H 'X-API-KEY: arbitaja_generic_api_key' \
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
      X-API-KEY: "arbitaja_generic_api_key"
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

## The API key

- There is one key per server: the `API_KEY` setting ([../operations/configuration.md](../operations/configuration.md)). Anyone who has it can record scores in any running competition, so keep it out of public repositories and logs.
- To change it, see [../operations/maintenance.md](../operations/maintenance.md).

## Removed endpoint

The old `POST /api/v1/competition/criteria/history/add?competition_id=...`, which took query or form parameters, has been removed. Scripts that used it must switch to the JSON request above.
