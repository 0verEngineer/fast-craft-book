#!/usr/bin/env python3
"""M36: tests of tools/ci/release_body.py (the text of the one GitHub release). python3 tools/ci/test_release_body.py"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import release_body  # noqa: E402

MASTER = """The intro of master.

### Fixed
- The book list no longer shows an entry twice when two viewers list the same recipe; the case is in the debug log
  area `list`.
- A search for a mod name no longer finds items of other mods.
"""


def changelog(version, body):
    return "# Changelog\n\n## [Unreleased]\n\n### Fixed\n- later\n\n## [" + version + "] - 2026-12-08\n\n" + body + \
        "\n## [1.0.0] - 2026-01-01\n\n### Fixed\n- old\n\n[1.0.0]: https://x\n"


class ReleaseBodyTest(unittest.TestCase):
    def test_section_is_the_version_only(self):
        lines = release_body.section(changelog("0.2.23-beta.1", "### Fixed\n- a\n"), "0.2.23-beta.1")
        self.assertEqual(["", "### Fixed", "- a", ""], lines)
        self.assertIsNone(release_body.section(changelog("0.2.23-beta.1", ""), "1.67.0"))

    def test_entries_join_wrapped_lines(self):
        e = release_body.entries(MASTER.splitlines())
        self.assertEqual(2, len(e))
        self.assertEqual(("Fixed", "The book list no longer shows an entry twice when two viewers list the same recipe; "
                          "the case is in the debug log area `list`."), e[0])

    def test_port_only_entries_grouped_by_versions(self):
        port = """Another intro wording.

### Fixed
- The book list no longer shows an entry twice when two viewers list the same recipe; it is in the debug log area `list`.
- The category tabs on the 1.20.1 inventory screen were cut off at the right edge.
"""
        own = port + "\n### Minecraft 26.3\n- Everything above as on 1.21.1.\n"
        text = release_body.body(MASTER, "0.2.23-beta.1", [("1.20.1", changelog("0.2.23-beta.1", port)), ("26.2", changelog("0.2.23-beta.1", port)),
                                                    ("26.3", changelog("0.2.23-beta.1", own)), ("26.4", None)])
        self.assertTrue(text.startswith(MASTER.rstrip("\n")))
        extra = text[len(MASTER.rstrip("\n")):]
        self.assertIn(release_body.HEADING, extra)
        self.assertIn("### Minecraft 1.20.1, 26.2, 26.3\n\n#### Fixed\n\n- The category tabs on the 1.20.1", extra)
        self.assertIn("### Minecraft 26.3\n\n- Everything above as on 1.21.1.", extra)
        self.assertNotIn("shows an entry twice", extra, "a reworded entry of master is master's")
        self.assertNotIn("intro", extra.lower())
        self.assertNotIn("later", extra, "Unreleased is not the version")
        self.assertEqual(1, extra.count("The category tabs"))

    def test_nothing_extra_when_the_ports_match(self):
        text = release_body.body(MASTER, "0.2.23-beta.1", [("26.2", changelog("0.2.23-beta.1", MASTER))])
        self.assertEqual(MASTER.rstrip("\n") + "\n", text)

    def test_wrap_like_the_changelog(self):
        w = release_body.wrap("word " * 40)
        self.assertTrue(w.startswith("- word"))
        self.assertTrue(all(len(l) <= 120 for l in w.splitlines()))
        self.assertTrue(all(l.startswith("  ") for l in w.splitlines()[1:]))


if __name__ == "__main__":
    unittest.main()
