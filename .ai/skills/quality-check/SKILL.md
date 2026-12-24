---
name: quality-check
description: Check changed files before completion or on request. Include simplification, security and review.
---

# Quality check

Inspect `git status --short` and the applicable diff, including new files. Check the requested PR against its base. If nothing substantive changed, stop. Check repository instructions and configuration for additional checks.

## Documentation only

Use these steps for text alone. Also run the full review for code, configuration, executable examples, security changes or API contract changes. Honor explicit requests for individual skills.

1. Simplify the wording. Compare the result with the original. Preserve requirements, exceptions, risks, examples, identifiers and history.
2. Check for secrets, unsafe instructions and detailed exploit steps. Compare private `app/.env` values in a script only. Do not print them. Example defaults are public.
3. Review each file against the applicable rules, decisions, spec and code. Check facts, links, commands, dates, status and task lists. For history, preserve the original context.
4. Apply the common checks below.

## Full review

1. Run `code-simplifier` on changed files. Preserve behavior.
2. Run `security-check` for permission gaps, data exposure and abuse.
3. Run `code-review` against project rules and best practices.

## Common checks

1. Correct clear findings. Ask before broad refactors, behavior changes, API or authentication changes and ambiguous trade-offs.
2. Check all affected rules, pages, READMEs, specs and decisions against `.ai/rules/documentation.md`. Include `Checked against code` dates, tasks and status.
3. Run the [applicable checks](../../../AGENTS.md#checks-before-finishing). Follow `markdown-standards` for Markdown and `mermaid-diagrams` for diagrams. Review available editor diagnostics. Correct local errors and repeat affected checks.
4. Report simplifications, security and review fixes, results, unresolved issues and checks that could not run. Give the reason for each gap.
