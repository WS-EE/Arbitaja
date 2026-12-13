---
name: code-review
description: Perform structured code reviews and apply clear review findings against project rules and best practices. Use when reviewing code, checking changes before merge, auditing code quality, fixing review findings, or when the user mentions code review, PR review, quality check, or fix what review found.
---

# Code Review Workflow

Systematic review of code changes against workspace rules and best practices.

## When to Use

- User requests a code review
- Feature branch ready for feedback before merge
- Assessing unexpected changes for safety
- User asks to fix, apply, or address findings from a previous code review

## Review Process

### 1. Confirm Scope

- Use the requested files or commits. If scope is unspecified, inspect `git status --short` and
  the staged and unstaged diffs for active changes, including relevant new files.
- Note each file's role, such as source, configuration, documentation, tests, or infrastructure.

### 2. Collect Applicable Rules

Gather from:

- `AGENTS.md`: the overview, conventions and checks
- `.ai/rules/documentation.md`, which always applies, and every `.ai/rules/*.md` whose `paths:` match the changed files
- `accepted` decision records in `.ai/decisions/` that those rules link to
- the `ready` or `in-progress` spec in `.ai/specs/` that the change implements
- the `docs/` page that the code-area map in `documentation.md` names for the changed code

Group into: standards, architecture, framework, performance, security, testing, docs.

### 3. Inspect Each File

For every applicable rule, classify as:

- **Compliant** - meets the standard
- **Partial** - mostly meets, minor issues
- **Non-compliant** - violates the standard

Assign severity:

- **Critical** - security/correctness/data loss
- **High** - significant standard violations or likely bugs
- **Medium** - maintainability, clarity, missing tests
- **Low** - style or minor consistency improvements

### 4. Summarize Findings

Use this format per file:

```markdown
### File: path/to/file.ext

- Overall: Minor issues
- Critical: 0, High: 1, Medium: 2, Low: 0

**Key Findings**
- [High] Architecture – Controller calls a persistence adapter directly (rules/backend-hexagonal.md, Package layout)
- [Medium] Testing – No regression test for new branch

**Suggested Fixes**
1. Call the `port.in` use case instead
2. Add unit test covering the new edge case
```

Reference the exact rule behind each issue.

### 5. Propose Fixes

- Prioritize by impact (critical → low)
- Keep changes minimal and focused
- Run linters/tests after fixes
- Avoid refactors unless requested

### 6. Close Review

- Deliver final summary with ordered fix list
- Label issues as **must-fix** vs **nice-to-have**

## Feedback Format

For each issue, provide:

- **What** - the specific problem
- **Why** - which rule/standard it violates
- **How** - concrete fix with code sample if helpful

## Applying Review Findings

When the user asks to fix, apply, address, or clean up review findings:

1. Prioritize Critical and High findings first.
2. Apply clear Medium and Low fixes when they are local, low-risk, and behavior-preserving.
3. Ask before broad refactors, behavioral changes, API contract changes, or ambiguous tradeoffs.
4. Keep changes minimal and focused on the reviewed diff.
5. After edits, run linting or tests relevant to the changed files.
6. Fix any issues introduced by the review fixes.

## Exit Criteria

Review complete when:

1. Every in-scope file checked against relevant rules
2. Issues documented with severity and references
3. User can clearly decide next actions (fix/defer/approve)

## Project Checklist

Check these in addition to the general review. Each line names its source.

### Backend

- Layering follows the ArchUnit rules: controllers call only `port.in`, and modules don't import each other's entities (`rules/backend-hexagonal.md`, `decisions/0002.*`).
- A new or changed endpoint has the right `@Requires…Permission` key, and `docs/admin/users-roles-permissions.md` is updated. A new public path is in `app.public-apis` and `docs/security.md`.
- A delete checks dependants and throws `EntityInUseException` (409). It never cascades scoring history: scores go only through the lifecycle of `decisions/0024.*` and `0027.*` (`docs/admin/deleting-things.md`).
- Changes to `POST /v2/scoring/history` keep the contract in `docs/app/add_history.md`, which outside scripts depend on.
- DTO class names and `@Operation` annotations stay stable, because the frontend types are generated from them.
- Schema changes are new Liquibase changesets, never edits to applied ones. JPA entities are updated in every module that maps the table, and so is the ERD (`rules/database.md`).

### Frontend

- API calls go through `apiClient` and check `response.success` before showing success.
- Alerts are plain text. API data never goes into `v-html` or HTML strings without `escapeHtml` (`decisions/0006.*`).
- Routes and buttons are guarded with the same permission keys as the backend.

### Docs

- Every rule, `docs/` page, README and spec that describes the changed behaviour is updated in the same change, with the `Checked against code` date bumped (`rules/documentation.md`).
- A fact that has a `docs/` page is linked from rules, not copied (`decisions/0008.*`).
- Markdown passes the `markdown-standards` checks, and diagrams follow `mermaid-diagrams`.

### Severity Hints

- Losing scores, cascading deletes, an endpoint without a permission check, or HTML injection: **Critical**.
- Going against an `accepted` decision without the user's agreement: **High**. Report it; don't fix it silently.
