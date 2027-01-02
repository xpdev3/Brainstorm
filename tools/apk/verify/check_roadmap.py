#!/usr/bin/env python3
"""Checks that the APK's roadmap is still the web app's roadmap.

``projects/placement365/index.html`` is where the 52-week plan was written; ``Roadmap.java`` is the
copy that ships inside the APK. A copy is only worth having if it is provably the same plan, so this
parses the page's ``ROADMAP`` array — string-aware, because the titles contain apostrophes and commas
— and compares it cell by cell with the Java table: phase, title, and all three deliverables, 52
weeks, 156 deliverables.

    python3 tools/apk/verify/check_roadmap.py

Exit code 0 means every cell matched. A drift is printed week by week, so a re-worded deliverable on
the web page is a failing check until the APK is rebuilt with it.
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
PAGE = ROOT / "projects" / "placement365" / "index.html"
JAVA = (ROOT / "projects" / "prism" / "android" / "src" / "brainstorm" / "prism" / "android"
        / "Roadmap.java")

ORDER = ("w", "phase", "title", "d")


def slice_literal(text, start):
    """The array literal that starts at the first `[` after `start`, balancing brackets."""
    index = text.index("[", start)
    depth = 0
    quote = None
    out = []
    while index < len(text):
        char = text[index]
        if quote:
            out.append(char)
            if char == "\\":
                out.append(text[index + 1])
                index += 2
                continue
            if char == quote:
                quote = None
        else:
            if char in "\"'`":
                quote = char
            out.append(char)
            if char == "[":
                depth += 1
            elif char == "]":
                depth -= 1
                if depth == 0:
                    return "".join(out)
        index += 1
    raise SystemExit("ROADMAP: the array literal never closes")


def split_top_level(body, separator=","):
    parts, current, depth, quote = [], [], 0, None
    for position, char in enumerate(body):
        if quote:
            current.append(char)
            if char == quote and body[position - 1] != "\\":
                quote = None
            continue
        if char in "\"'`":
            quote = char
            current.append(char)
            continue
        if char in "[{(":
            depth += 1
        elif char in "]})":
            depth -= 1
        if char == separator and depth == 0:
            parts.append("".join(current))
            current = []
        else:
            current.append(char)
    if "".join(current).strip():
        parts.append("".join(current))
    return parts


def strings_in(fragment):
    return [a or b for a, b in re.findall(r"\"([^\"]*)\"|'([^']*)'", fragment)]


def pwa_rows(page_text):
    literal = slice_literal(page_text, page_text.index("ROADMAP"))
    literal = re.sub(r"//[^\n]*", "", literal)          # comments
    literal = re.sub(r"/\*.*?\*/", "", literal, flags=re.S)
    rows = []
    for part in split_top_level(literal.strip()[1:-1]):
        part = part.strip()
        if not part.startswith("{"):
            continue
        row = {}
        for key in ("phase", "title"):
            match = re.search(r"\b%s\s*:\s*(\"[^\"]*\"|'[^']*')" % key, part)
            row[key] = strings_in(match.group(1))[0] if match else ""
        match = re.search(r"\bw\s*:\s*(\d+)", part)
        row["w"] = int(match.group(1)) if match else 0
        match = re.search(r"\bd\s*:\s*\[(.*?)\]", part, flags=re.S)
        row["d"] = strings_in(match.group(1)) if match else []
        rows.append(row)
    return rows


def java_rows(java_text):
    start = java_text.index("WEEKS = {")
    body = java_text[start:java_text.index("};", start)]
    rows = []
    for match in re.finditer(r"\{([^{}]*)\}", body):
        cells = [cell.replace('\\"', '"').replace("\\\\", "\\")
                 for cell in re.findall(r'"((?:[^"\\]|\\.)*)"', match.group(1))]
        rows.append(cells)
    return rows


def main():
    for path in (PAGE, JAVA):
        if not path.exists():
            sys.exit("missing %s" % path.relative_to(ROOT))

    pwa = pwa_rows(PAGE.read_text())
    java = java_rows(JAVA.read_text())

    print("web page : %d weeks, %d deliverables" % (len(pwa), sum(len(r["d"]) for r in pwa)))
    print("APK      : %d weeks, %d deliverables" % (len(java), sum(len(r) - 2 for r in java)))

    failures = 0
    if len(pwa) != len(java):
        print("FAIL week count differs")
        failures += 1
    for index, (want, got) in enumerate(zip(pwa, java), start=1):
        expected = [want["phase"], want["title"]] + want["d"]
        if got != expected:
            failures += 1
            print("FAIL week %d\n  page: %s\n  apk : %s" % (index, expected, got))
        if len(want["d"]) != 3:
            failures += 1
            print("FAIL week %d has %d deliverables on the page" % (index, len(want["d"])))

    if failures:
        sys.exit("%d difference(s) — rebuild the APK's Roadmap from the page" % failures)
    print("ALL PASS — %d cells match exactly" % (len(java) * 5))


if __name__ == "__main__":
    main()
