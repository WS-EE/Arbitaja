---
name: markdown-standards
description: Write or review Markdown in docs, rules, specs, decisions, skills and READMEs.
---

# Markdown standards

Follow the Markdown Guide for basic and extended syntax. Apply these rules outside `app/frontend/`. See `.markdownlint-cli2.jsonc` for lint exclusions. Line length has no limit. The logo can use `<img>`.

## Format

- Use YAML frontmatter only for tools. Use `paths:` in area rules and `name:` and `description:` in skills.
- Use unique ATX headings such as `## Section`. Start at level 1. Do not skip levels or go below level 4. Omit final punctuation. Do not use emphasis as a heading.
- Leave a blank line before and after each heading, list, table and fenced block.
- Number ordered lists consecutively from 1.
- Keep tables simple. Use `:---`, `:---:` or `---:` for alignment. Do not use bare `---`.
- Specify the language on each fence. Use `nginx` for nginx configuration and `text` for directory trees, nftables rules and other plain text. Omit spaces just inside inline code marks.
- Prefer Markdown links. Use HTML only for complex structures that Markdown cannot represent. Avoid inline HTML.
- Check each internal link and fragment against its target heading. MD051 checks only anchors in the same file. Lint also misses table alignment.
- End files with one newline. Remove trailing spaces except two for an intentional line break.

See [examples](examples.md) if necessary.

## Repository files

- Start `docs/` pages with [the required header](../../../docs/README.md#writing-a-page) (`Audience · Describes · Checked against code`).
- Use `.ai/specs/_template.md` and `.ai/decisions/_template.md`. Keep status in the filename only.

## Checks

From the repository root, run [markdownlint with Docker](../../../docs/README.md#writing-a-page) or use Podman.

```bash
podman run --rm -v "$PWD:/w:Z" -w /w docker.io/davidanson/markdownlint-cli2:v0.17.2
```

For automatic spacing repairs, put `-u "$(id -u):$(id -g)"` before the image and `--fix` after it. Correct the remaining problems manually, including fence languages, list numbers and headings.
