#!/usr/bin/env python3
"""M36: the text of the one GitHub release of a version (tools/ci/github_release.sh, the NeoForge run of master).

The notes of master (build/release-notes.md) come first. Then the entries that only the port branches have (a fix of one
Minecraft version, e.g. a fix of the 1.20.1 screen) under "## Only in some Minecraft versions": the same entry on several
ports is listed once under all of them ("### Minecraft 26.1.2, 26.2"), with its category ("#### Fixed"; a port's own
"### Minecraft <mc>" section without one). An entry counts as
master's when master has the same text or one that differs only in a few words (a reworded line, SIMILAR); the intro
paragraph of each section is not compared.

    python3 tools/ci/release_body.py --version 0.2.23-beta.1 --notes build/release-notes.md \\
        --port 26.1.2=<CHANGELOG.md of 26.1.2> [--port ...] --out build/release-body.md

Python 3 standard library only. Tests: tools/ci/test_release_body.py.
"""
import argparse
import difflib
import re
import sys
import textwrap

SIMILAR = 0.85
HEADING = "## Only in some Minecraft versions"


def section(changelog, version):
    """The lines of the "## [<version>]" section of a CHANGELOG text (without its heading and link references), or None."""
    lines = changelog.splitlines()
    start = None
    for i, line in enumerate(lines):
        if line.startswith("## [" + version + "]"):
            start = i + 1
        elif start is not None and line.startswith("## ["):
            return [l for l in lines[start:i] if not re.match(r"^\[[^\]]+\]: ", l)]
    return None if start is None else [l for l in lines[start:] if not re.match(r"^\[[^\]]+\]: ", l)]


def entries(lines):
    """[(category, entry)] of a section: the "- " bullets (with their wrapped lines, joined) under their "### " heading."""
    out = []
    category = None
    current = None
    for line in lines:
        if line.startswith("### "):
            category = line[4:].strip()
            current = None
        elif line.startswith("- ") and category is not None:
            current = [line[2:].strip()]
            out.append((category, current))
        elif current is not None and line.startswith("  ") and line.strip():
            current.append(line.strip())
        else:
            current = None
    return [(c, " ".join(parts)) for c, parts in out]


def normal(text):
    return re.sub(r"\s+", " ", text).strip().lower()


def on_master(entry, master):
    n = normal(entry)
    return any(n == m or difflib.SequenceMatcher(None, n, m).ratio() >= SIMILAR for m in master)


def wrap(text, width=120):
    """A bullet wrapped like the CHANGELOG ("- ", wrapped lines indented by two spaces)."""
    return textwrap.fill(text, width, initial_indent="- ", subsequent_indent="  ", break_long_words=False, break_on_hyphens=False)


def port_only(master_lines, ports):
    """{(versions...): [(category, entry)]} of the entries not on master; ports is [(mc, section lines)] in order."""
    master = [normal(e) for _, e in entries(master_lines)]
    found = {}  # normal(entry) -> [category, entry, [mc...]]
    order = []
    for mc, lines in ports:
        for category, entry in entries(lines):
            if on_master(entry, master):
                continue
            key = normal(entry)
            if key not in found:
                found[key] = [category, entry, []]
                order.append(key)
            if mc not in found[key][2]:
                found[key][2].append(mc)
    groups = {}
    for key in order:
        category, entry, mcs = found[key]
        groups.setdefault(tuple(mcs), []).append((category, entry))
    return groups


def body(notes, version, ports):
    """notes: master's release notes; ports: [(mc, CHANGELOG text or None)]."""
    master_lines = notes.splitlines()
    sections = []
    for mc, text in ports:
        lines = section(text, version) if text is not None else None
        if lines is None:
            print(f"::warning::no section {version} in the CHANGELOG of {mc}: its own entries are not in the release text")
            continue
        sections.append((mc, lines))
    groups = port_only(master_lines, sections)
    out = notes.rstrip("\n")
    if groups:
        out += "\n\n" + HEADING + "\n"
        for mcs, items in groups.items():
            out += "\n### Minecraft " + ", ".join(mcs) + "\n"
            categories = []
            for category, _ in items:
                if category not in categories:
                    categories.append(category)
            for category in categories:
                # a port's own "### Minecraft <mc>" section is already under its "### Minecraft <mc>" heading
                out += "\n" if category.startswith("Minecraft ") else "\n#### " + category + "\n\n"
                out += "\n".join(wrap(e) for c, e in items if c == category) + "\n"
    return out + "\n"


def main(argv):
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--version", required=True)
    p.add_argument("--notes", required=True)
    p.add_argument("--port", action="append", default=[], help="<mc>=<path of its CHANGELOG.md> (missing file: skipped)")
    p.add_argument("--out", required=True)
    a = p.parse_args(argv)
    with open(a.notes, encoding="utf-8") as f:
        notes = f.read()
    ports = []
    for spec in a.port:
        mc, _, path = spec.partition("=")
        try:
            with open(path, encoding="utf-8") as f:
                ports.append((mc, f.read()))
        except OSError:
            ports.append((mc, None))
    text = body(notes, a.version, ports)
    with open(a.out, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    extra = text[len(notes.rstrip("\n")):].strip()
    print(extra if extra else "no entries that only the ports have")


if __name__ == "__main__":
    main(sys.argv[1:])
