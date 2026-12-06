---
name: quality-check
description: >-
  Runs the pre-completion quality orchestrator after substantive Agent work:
  simplifier, security-check, code-review, and validation per AGENTS.md or repo
  conventions (any language or build system). Use when the user asks to finish work,
  run quality checks, wrap up a task, or says quality-check. Prefer invoking explicitly
  in Agent mode; not tied to Ask/Debug/Plan.
---

# Quality check (finish-work orchestrator)

Use the checks in `AGENTS.md` ("Checks before finishing"). Discover any remaining checks from the project's
documentation and configuration.

Use this when wrapping **Agent** work that changed code or configuration. If nothing substantive changed, skip invented cleanup and answer normally.

## Orchestrator (run in order)

1. Check whether this turn changed code, configuration or documentation (`git status --short`). If nothing changed, don't invent cleanup work; continue to the final response. For a docs-only change, steps 2–4 still apply: simplify wording, check for secrets, and review the text against the code.

2. If files changed, run the **code-simplifier** skill on the touched files to simplify and deslop the implementation while preserving exact behavior.

3. Run the **security-check** skill on the changed files to investigate security problems, permission gaps, data exposure, and abuse paths.

4. Run a full **code-review** skill pass on the changed files against project rules and best practices.

5. Apply clear security-check and code-review findings for correctness, security, standards, and maintainability. Ask before broad refactors, behavior changes, API contract changes, auth model changes, or ambiguous tradeoffs.

6. Run the checks from the `AGENTS.md` table that match what changed:
   - backend: `./mvnw test`, or `./mvnw verify`
   - frontend: `npm run build`
   - Markdown: markdownlint
   - diagrams: render them with mermaid-cli

   Review editor diagnostics if available. Fix clear local issues introduced by the work, and report checks that couldn't run, for example the E2E tests without PostgreSQL.

7. Confirm the docs are in step (`.ai/rules/documentation.md`): rules, `docs/` pages and their `Checked against code` dates, the spec's task list and status, and any decision record.

8. Keep the final response concise: summarize simplification, security fixes, review fixes, validation, and any unresolved findings.
