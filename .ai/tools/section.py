"""Read an outline or one section of a repository Markdown page."""

import argparse
import re
from pathlib import Path


def headings(lines):
    fence = None
    for index, line in enumerate(lines):
        if fence:
            if fence.fullmatch(line.strip()):
                fence = None
            continue
        marker = re.match(r"\s*(`{3,}|~{3,})", line)
        if marker:
            run = marker[1]
            fence = re.compile(run[0] + "{%d,}" % len(run))
            continue
        heading = re.match(r"^(#{1,4}) +(.+)$", line)
        if heading:
            yield index, len(heading[1]), heading[2].strip()


def select(page, title=None):
    lines = page.splitlines()
    outline = list(headings(lines))
    if title is None:
        return "\n".join(lines[i] for i, _, _ in outline)

    matches = [n for n, (_, _, name) in enumerate(outline) if name.casefold() == title.casefold()]
    if len(matches) != 1:
        raise ValueError("Select one unique heading from the outline.")
    position = matches[0]
    start, level, _ = outline[position]
    end = next((i for i, depth, _ in outline if i > start and depth <= level), len(lines))

    # Keep each parent's introduction, including prerequisites and warnings.
    excerpt = lines[start:end]
    for n in range(position - 1, -1, -1):
        i, depth, _ = outline[n]
        if depth < level:
            excerpt = lines[i:outline[n + 1][0]] + excerpt
            level = depth
    return "\n".join(excerpt).strip()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("page", type=Path)
    parser.add_argument("heading", nargs="?", help="Exact heading. Omit for an outline.")
    args = parser.parse_args()
    try:
        print(select(args.page.read_text(encoding="utf-8"), args.heading))
    except (OSError, ValueError) as error:
        parser.error(str(error))
