# How to add points to a competitor in a competition

## Info
Send a `POST` request to `/api/v2/scoring/history` with a JSON body and the API key header.

Body fields (all required):
  - `competition_id`
  - `competitor_id`
  - `criteria_id`
  - `points`: a number, `0` or higher. Decimals are allowed.
> You can find the IDs on the `competition edit` page in the `admin panel`.

Header:
  - `X-API-KEY`
> This is the `API_KEY` value in the `.env` file.

Responses:
  - `201 Created`: the score was recorded. The response body is the new history entry.
  - `401 Unauthorized`: the `X-API-KEY` header is missing or wrong.
  - `400 Bad Request`: a field is missing, the points are above the criterion's maximum, or the competition isn't running right now.
  - `404 Not Found`: the competition, competitor or criterion doesn't exist, or the competitor isn't in that competition.

> The old `POST /api/v1/competition/criteria/history/add?competition_id=...` endpoint, which took query or form parameters, has been removed. Scripts that used it must switch to the JSON request below.

## Examples
These are only examples. You might need `https` instead of `http`.

The host in these examples (`arbitaja.ee`) depends on how the environment variable `VITE_APP_BASE_URL` was set. That variable is used when the frontend is built and for [CORS](https://en.wikipedia.org/wiki/Cross-origin_resource_sharing) on the backend.

### cURL
This example adds points using curl and test data:
```bash
curl -X POST 'http://arbitaja.ee/api/v2/scoring/history' \
    -H 'X-API-KEY: arbitaja_generic_api_key' \
    -H 'Content-Type: application/json' \
    -d '{"competition_id": 35, "competitor_id": 47, "criteria_id": 30, "points": 2}'
```

### Ansible
You can also add history from an Ansible task.

This goes in the tasks section of the playbook:
```yaml
- name: Add competition criteria history
  ansible.builtin.uri:
    url: "http://arbitaja.ee/api/v2/scoring/history"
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
