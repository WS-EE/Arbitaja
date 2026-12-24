"""Report file token counts. A budget is advisory and never truncates input."""

import re
from pathlib import Path

import tiktoken

ROOT = Path(__file__).resolve().parents[2]
AI = ROOT / ".ai"
ENCODING = tiktoken.get_encoding("o200k_base")


def count(path):
    return len(ENCODING.encode_ordinary(path.read_text(encoding="utf-8")))


def report(label, total, budget=None):
    status = "Warning" if budget is not None and total > budget else ""
    print(f"| {label} | {total:,} | {budget or '—'} | {status} |")


def main():
    print("## Documentation tokens (o200k_base)\n")
    print("Warnings are advisory. Keep all required context.\n")
    print("| Scope | Tokens | Budget | Result |")
    print("| :--- | ---: | ---: | :--- |")
    rules = AI / "rules"
    always = rules / "documentation.md"
    report("AGENTS.md and documentation.md", count(ROOT / "AGENTS.md") + count(always), 1500)
    skills = AI / "skills"
    report("Documentation checks", sum(count(skills / name / "SKILL.md")
                                       for name in ("quality-check", "markdown-standards")), 1500)
    for rule in sorted(rules.glob("*.md")):
        if rule != always:
            report(rule.stem, count(rule), 3000)

    records = sorted((AI / "decisions").rglob("[0-9]*.md"))
    for record in records:
        report("Decision " + record.name.split(".")[0], count(record), 750)

    for label, files in (
        ("Reference pages", (ROOT / "docs").rglob("*.md")),
        ("Active specs", (AI / "specs").glob("[0-9]*.md")),
        ("Historical specs", (AI / "specs/inactive").glob("[0-9]*.md")),
    ):
        report(label, sum(map(count, files)))

    descriptions = (re.search(r"^description: (.+)$", path.read_text(encoding="utf-8"), re.M)
                    for path in skills.glob("*/SKILL.md"))
    report("Skill descriptions", sum(len(ENCODING.encode_ordinary(m[1])) for m in descriptions if m))


if __name__ == "__main__":
    main()
