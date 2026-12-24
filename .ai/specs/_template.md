<!-- Use NNNN.status.short-name.md. Use only draft, ready, in-progress, done or dropped in the filename. Do not repeat the status in the text. Use inactive/ for done and dropped specs (decisions/0022.*). -->
# NNNN: Title

Author: · Created: YYYY-MM-DD · Branch: · Done in:

## Problem

What is wrong or missing? Who does this affect (admin, judge, competitor, external tool or spectator)? Link to related issues.

## Goal

Give the expected result in one or two sentences.

## Out of scope

List the changes to exclude.

## Behaviour

What will users see? Include screens, API calls, permissions (`PermissionCode` keys) and errors.

## Technical notes

- Backend module (`pam`, `competition`, `scoring`), new use cases and ports, `/v2/...` endpoints and changes to `app.public-apis`
- New Liquibase changesets and JPA entities in each module that maps the table. Do not edit an applied changeset.
- Frontend routes, `apiClient` methods and `npm run generate:api`
- Related decisions (`decisions/NNNN.*`). List conflicts. For each conflict, did the user accept the risk?

## Acceptance criteria

- [ ] …
- [ ] Applicable unit, IT or E2E tests (see `rules/backend-testing.md`)
- [ ] Updates to `.ai/rules/…`, module README and `docs/` (see `rules/documentation.md`)

## Open questions

- …

## Deviations

At completion, list differences from the spec and their causes.
