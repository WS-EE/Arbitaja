---
name: markdown-standards
description: Markdown formatting standards for documentation, rule, spec, decision and skill files. Use when creating, editing, or reviewing Markdown files (.md), or when the user asks about markdown formatting best practices.
---

# Markdown Documentation Standards

## Requirements

- Follow the official Markdown Guide for all basic and extended syntax
- Maintain clear document structure with proper heading hierarchy
- Use YAML front matter only where a tool reads it: `paths:` in `.ai/rules/*.md`, `name:` and `description:` in `.ai/skills/*/SKILL.md`
- Maximum heading depth: 4 levels
- Keep tables simple and readable with proper alignment

## Critical Formatting Rules

### Headings (MD022, MD026, MD024)

- **ALWAYS** add blank line before and after headings
- Use ATX-style headings with space after hash: `# Heading`
- Maintain proper heading hierarchy (don't skip levels)
- **NEVER** use trailing punctuation in headings (no colons, periods, exclamation marks)
- **NEVER** use duplicate heading content within the same document

### Lists (MD032, MD029)

- **ALWAYS** surround lists with blank lines
- Use **sequential numbering** for ordered lists: 1, 2, 3 (NOT 4, 5, 6 or 1, 1, 1)
- Start ordered lists with 1

### Tables (MD058)

- **ALWAYS** surround tables with blank lines
- Use proper alignment indicators: `:---`, `:---:`, `---:`

### Code Blocks (MD031, MD040, MD038)

- **ALWAYS** surround fenced code blocks with blank lines
- **ALWAYS** specify language for code blocks: `typescript`, `bash`, `yaml`
- Never use bare ``` without language specification
- **NEVER** use spaces inside code span elements: `code` not ` code `

### Links and References (MD051, MD033)

- **ALWAYS** validate internal link fragments (anchors)
- Ensure linked sections/headings actually exist
- Use markdown links instead of HTML `<a>` tags when possible

### File Structure (MD047, MD009)

- **ALWAYS** end files with single newline character
- **NEVER** use trailing spaces (except for line breaks with 2 spaces)

### Emphasis vs Headings (MD036)

- **NEVER** use emphasis (bold/italic) as heading replacement
- Use proper heading levels instead of **Bold Text**

### HTML Elements (MD033)

- Avoid inline HTML when possible
- Only use HTML for complex structures not supported in markdown

## Examples

**Good:**

````markdown
# Document Title

## Section Heading

Content with **bold text** and _italics_.

### Subsection

Here is a list with proper spacing:

- First item
- Second item

Here is a properly numbered ordered list:

1. First step
2. Second step
3. Third step

| Name |  Type  | Description |
| :--- | :----: | ----------: |
| id   | number | Primary key |
| name | string | User's name |

Code example with language specified:

```typescript
function example(): void {
  console.log("Hello, Universe!");
}
```

Valid internal link: [See examples](#examples)
````

**Bad:**

````markdown
# Incorrect Heading:
content without proper spacing

### Another heading!
- List without spacing
- Second item

4. Starting with wrong number
5. Continuing incorrectly

|| No | spacing | around ||

```
function withoutLanguageSpecified() {}
```

<a href="#nonexistent">Broken link</a>
````

## Summary of Critical Rules

- ATX-style headings with space after hash, no trailing punctuation
- Proper heading hierarchy (don't skip levels)
- Blank line before and after headings, lists, tables, and code blocks
- Sequential numbering for ordered lists starting with 1
- Always specify language in fenced code blocks
- Validate all internal link fragments
- End files with exactly one newline
- Never use bold/italic as heading replacements
- Use markdown links instead of HTML when possible

## In This Repository

### What it applies to

All Markdown outside `app/frontend/`: `AGENTS.md`, `.ai/` (rules, specs, decisions, skills), `docs/`, and the READMEs.

### Checking

Run markdownlint from the repository root. The settings are in `.markdownlint-cli2.jsonc` (line length off, `<img>` allowed for the logo):

```bash
docker run --rm -v "$PWD:/w" -w /w davidanson/markdownlint-cli2:v0.17.2
```

or

```bash
podman run --rm -v "$PWD:/w:Z" -w /w docker.io/davidanson/markdownlint-cli2:v0.17.2
```

Add `--fix` and `-u "$(id -u):$(id -g)"` to repair blank lines and spacing automatically. Fix the rest by hand: code fence languages, list numbering, emphasis used as a heading.

markdownlint doesn't check two of the rules above:

- **Table alignment rows** must use `:---` (left), `:---:` or `---:`, never a bare `---`.
- **Anchors in links to other files** (`page.md#section`) must match a heading in that file. MD051 checks anchors within the same file only.

### Page formats

- **`docs/` pages** start with the header line described in `docs/README.md`: `Audience · Describes · Checked against code`.
- **Specs and decision records** follow `.ai/specs/_template.md` and `.ai/decisions/_template.md`. Their status is part of the file name, not the text.
- **Code fences** without a real language use `text`, for example directory trees and nftables rules. nginx configuration uses `nginx`.
