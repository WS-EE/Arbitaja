---
name: repository-rules-guide
description: Create or update the area rules in .ai/rules (Markdown with paths frontmatter) when a durable, testable convention is needed. Use when adding a rule, changing a rule's scope, moving code that a rule describes, or when the user asks where a convention should be written down.
---

# Repository Rules Guide

Area rules live in `.ai/rules/*.md`. Claude Code loads them through the `.claude/rules` symlink; other agents read them as `AGENTS.md` says. `AGENTS.md` holds the project overview, commands and checks. `.ai/rules/documentation.md` holds the documentation policy. Don't repeat either of them in every rule.

## Where a fact belongs

| Kind of content | Put it in |
| :--- | :--- |
| How an area's code is built and how to change it: layout, layering, conventions, pitfalls | a rule in `.ai/rules/` |
| What the system does, or how to use, run or integrate with it: permissions, delete rules, env settings, public paths, API contracts | a page in `docs/`, linked from the rule (`decisions/0008.*`) |
| Why something deliberate is the way it is, and the risk of changing it | a decision record in `.ai/decisions/`, linked from the rule |
| What to build next | a spec in `.ai/specs/` |
| Project-wide commands and checks | `AGENTS.md` |

## Rule shape

Rules are Markdown (`.md`), not `.mdc`. Claude Code reads only `.md` files and the `paths:` key (`decisions/0009.*`).

```markdown
---
paths:
  - "app/backend/src/main/java/com/arbitaja/backend/**"
  - "docs/admin/**"
---

# Area name

What is true now, and what to do when changing it.

## Section

- Testable, repository-specific requirements.
- Non-obvious constraints, with a link to the decision behind them: `(see decisions/0003.*)`.
- Links to the `docs/` page that holds the reference facts, instead of copying them.
```

- **`paths:`** lists repository-relative globs. The rule loads when an agent touches a matching file. Include the `docs/` folder whose pages describe the area, so editing a page loads the rule for its code.
- **No `paths:`** means the rule loads in every session. Only `documentation.md` works this way; keep it that way unless a policy really applies to every change.

## Guidance

- Prefer a short rule that changes behaviour over a style tutorial.
- Describe what is true now. History and reasons go in decision records.
- Refer to decisions and specs by number (`decisions/0003.*`, `specs/0002.*`), because their file names change with their status.
- Remove product names, infrastructure and examples copied from other projects.
- Include an example only when it prevents a likely mistake.
- Create and edit rules in `.ai/rules/` only, never through `.claude/`. `.claude/rules` is a symlink.

## When adding or renaming a rule

1. Add it to the area list in `AGENTS.md`.
2. If it covers code that has a `docs/` page, add the pair to the code-area map in `.ai/rules/documentation.md`.
3. When code moves, update the `paths:` of every rule that describes it.

## Validation

1. **Frontmatter parses and the globs match files.** Check from the repository root:

   ```bash
   git ls-files 'app/backend/src/main/java/com/arbitaja/backend/**' | head
   ```

   A glob that matches nothing means agents never see the rule.
2. **No other rule says the opposite.** Search for contradictory rules covering the same files: `grep -rn "<topic>" .ai/rules`.
3. **The rule agrees with `AGENTS.md`, with the `accepted` records in `.ai/decisions/`, and with the code.** If it goes against an accepted decision, ask the user first (`documentation.md`).
4. **The links resolve.** Run markdownlint (see the `markdown-standards` skill). `.claude/rules` must still be a symlink to `../.ai/rules`.
