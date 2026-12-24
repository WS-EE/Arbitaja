---
name: repository-rules-guide
description: Add or update area rules and paths in .ai/rules. Use when code moves or a convention needs a location.
---

# Repository rules

Edit only `.ai/rules/*.md`. Claude Code uses the `.claude/rules` symlink. Other agents follow `AGENTS.md`. Keep `.md` and `paths:` (`decisions/0009.*`). Claude Code cannot load `.mdc` rules.

## Content

| Information | Location |
| :--- | :--- |
| Layout, layers, conventions, constraints and mistakes to avoid | Area rule in `.ai/rules/` |
| Behavior, operation, integration, permissions, deletion, settings, public paths and API contracts | Reference page in `docs/`. Link from rules (`decisions/0008.*`). |
| Reason for a choice and risk of a change | Linked record in `.ai/decisions/` |
| Planned work | Spec in `.ai/specs/` |
| Overview, commands and checks | `AGENTS.md` and `docs/contributing.md` |
| Documentation policy and page map | `.ai/rules/documentation.md` |

Keep rules short. Give current, testable requirements for this repository. Link to reasons and plans by number (`decisions/0002.*`, `specs/0002.*`). Include an example only to prevent a likely mistake. Remove unrelated products, infrastructure and examples. Do not copy shared instructions or reference facts.

## Rule format

```markdown
---
paths:
  - "app/backend/src/*/java/com/arbitaja/backend/competition/**"
---

# Competition module

## Membership changes

Lock the competition row before a membership change.
```

Use paths from the repository root. Only `documentation.md` has no filter and applies to each session. Get approval for policy changes.

1. Match implementation files and tests by area. Add the rule to `AGENTS.md`.
2. For an area with reference pages, put its code and `docs/` paths in `<area>-reference.md` (0008). Keep implementation details in `<area>.md` with the same code paths (0047). Update the [shared table](../../rules/contracts.md) and the path tests.
3. Add each code and page pair to the [page map](../../rules/documentation.md#reference-pages).
4. When code moves, update each affected `paths:` list and cross-reference.

## Validation

1. Run `python3 -B -m unittest discover -s .ai/tools` from the repository root. Check that each pattern matches tracked files. For example, run `git ls-files ':(glob)app/backend/src/*/java/com/arbitaja/backend/competition/**'`.
2. Search `.ai/rules/` for conflicting requirements (`grep -rn "<topic>" .ai/rules`).
3. Compare each rule with the code, `AGENTS.md` and accepted decisions. On conflict, follow `documentation.md` before changes.
4. Check links. Run markdownlint (`markdown-standards`). Make sure that `.claude/rules` links to `../.ai/rules`.
