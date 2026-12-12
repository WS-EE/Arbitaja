<!-- Save as NNNN.status.short-name.md (status: draft | ready | in-progress | done | dropped); the status lives only in the file name. A done or dropped spec moves to inactive/ (decisions/0022.*). -->
# NNNN: Title

Author: · Created: YYYY-MM-DD · Branch: · Done in:

## Problem

What is wrong or missing today, and for whom: admin, judge, competitor, external tool or spectator. Link issues if there are any.

## Goal

What will be true when this is done, in one or two sentences.

## Out of scope

What this spec deliberately doesn't cover, so it isn't added along the way.

## Behaviour

How it should work from the user's side: screens, API calls, permissions (`PermissionCode` keys), and what happens on errors.

## Technical notes

- Backend: which module (`pam`, `competition`, `scoring`), new use cases and ports, endpoints under `/v2/...`, whether `app.public-apis` changes.
- Database: Liquibase changesets (never edit an applied one), and every module's JPA entities that map the table.
- Frontend: routes, `apiClient` methods, and `npm run generate:api`.
- Related decisions: `decisions/NNNN.*`. Say if this spec goes against one, and whether the user accepted that.

## Acceptance criteria

- [ ] …
- [ ] Tests: unit, IT or E2E as fits (see `rules/backend-testing.md`)
- [ ] Docs updated: `.ai/rules/…`, module README, `docs/` (see `rules/documentation.md`)

## Open questions

- …

## Deviations

Filled in when the spec is done: what was built differently and why.
