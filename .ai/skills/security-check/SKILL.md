---
name: security-check
description: Investigate changed code like a red-team reviewer for security bugs, permission gaps, data exposure, and abuse paths. Use when reviewing security, checking permissions, auditing auth or access control, or when the user mentions security-check, red team, pen test, vulnerability, permission gap, or security audit.
---

# Security Check

Thoroughly investigate the current feature for security problems and permission gaps. Think like a red-team tester, then suggest or apply focused fixes.

## When to Use

- User asks for a security review, security audit, red-team pass, or pen-test style assessment.
- User asks to check permissions, access control, auth, sensitive data, or trust boundaries.
- A finish-work workflow needs a security pass on changed files.

## Scope

- Prefer files changed in the current session.
- If session scope is unclear, inspect `git diff` and `git diff --cached`.
- For branch-level audits without a narrower scope, compare against the project's actual base branch.
- Include adjacent code only when needed to understand trust boundaries or permissions.

## Security Checklist

Look for exploitable issues and missing defenses:

- Authorization gaps, role bypasses, provider/tenant isolation bugs, and insecure direct object references.
- Authentication assumptions, session handling mistakes, token leaks, and unsafe redirects.
- Server/client trust boundary mistakes, especially client-side checks used as the only enforcement.
- Input validation gaps, unsafe parsing, injection risks, and unsanitized user-controlled data.
- XSS, HTML injection, unsafe URL handling, and unsafe rendering of localized or rich text.
- Sensitive data exposure in UI, logs, errors, network payloads, or persisted state.
- CSRF, CORS, cookies, security headers, and server-side or middleware defaults that weaken protection.
- File upload, media, or external URL handling risks.
- Dependency, generated SDK, or API contract changes that alter the security model.

## Project security rules (when present)

Before judging the diff, load the workspace’s own security standards and align findings to them—language- and stack-agnostic paths vary, for example:

- `docs/security.md`: public paths, cookies, the API key, CORS, and the before-going-live list
- `.ai/rules/backend-common.md`: `SecurityConfig`, login, the API-key filter
- `.ai/rules/backend-hexagonal.md`: the permission annotations and aspects
- `.ai/rules/frontend.md`: plain-text alerts, `escapeHtml`, route guards
- decision records `.ai/decisions/0024.*` (deletes only through the lifecycle), `0025.*` (outbound-only agent), `0005.*` (JSON 401) and `0006.*` (plain-text alerts)

If none exist, rely on the checklist below and general secure-design practice.

## Workflow

1. Identify the changed files and relevant trust boundaries.
2. Read project security rules (see **Project security rules** above), plus architecture or “known mistakes” docs when present.
3. Trace realistic abuse paths, not just type or style issues.
4. Classify findings by severity: Critical, High, Medium, Low.
5. Apply clear, local, behavior-preserving security fixes when requested by the workflow.
6. Ask before broad refactors, API contract changes, auth model changes, or ambiguous product/security tradeoffs.
7. Run relevant validation for edited files.

## Reporting

Lead with security findings, ordered by severity. For each finding, include:

- **What**: the vulnerable behavior or permission gap.
- **Why**: the exploit or data exposure risk.
- **How**: the focused fix or mitigation.

If no issues are found, say so and note any residual risk or validation gap.

## Known Trust Boundaries in This Repository

Check every change that touches these:

- **Sessions.** Requests are public only if their path is in `app.public-apis`. Everything else needs a session.
- **Permission checks on public paths.** On a public path, endpoint permissions come only from the `@Requires…Permission` aspects. Without a login, the PAM and competition aspects throw a `NullPointerException` instead of returning 401 (`specs/0002.*`). A new endpoint under a public path must still carry a permission annotation, and must be tested without a login.
- **Permission inheritance.** Checks follow `user_role` → `role_permissions` only. `ADMIN` is a key, not a superuser, and `role_relation` inheritance isn't followed.
- **Personal API keys.** `POST /v2/scoring/history` takes only a personal key (`common/security/ApiKeyAuthenticationFilter`); the key acts as its user, so `RECORD_SCORING_RESULTS` and the key's competition limit are checked per request. Check that a key never authenticates any other path or creates a session, that secrets are never logged or returned after creation, and that key management keeps the escalation check.
- **The frontend.** It renders user data. Alerts must stay plain text, and `v-html` or ECharts formatters need `escapeHtml`.

## Known Open Risks

Report a change that makes these worse. Don't report them again as new findings:

- Bean validation isn't on the classpath, so DTO annotations aren't enforced (`specs/0002.*`).
- Score recording doesn't check that the criterion is linked to the competition (`specs/0002.*`).
- The seeded test accounts (`competitor`, `noRolesTestUser`) are created in production too.
- Production CORS also allows `http://localhost:3000` with credentials.

## Checking Docs Changes

When the change is documentation:

- **Secrets.** Check that no real value from `app/.env` was copied into the docs. Compare values inside a script and never print them. Defaults from `.env-example` are public already.
- **Exploits.** Check that documented bugs are described without a step-by-step exploit.
