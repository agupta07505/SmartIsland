#!/usr/bin/env python3
"""Unit tests for .github/workflows/generate_release_notes.py."""

import tempfile
from pathlib import Path
import unittest

import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import generate_release_notes as grn  # noqa: E402


class GenerateReleaseNotesTests(unittest.TestCase):
    def test_parse_conventional_and_pr_suffix(self) -> None:
        kind, scope, clean = grn.parse_conventional("fix(samsung): read OEM timer custom views (#188)")
        self.assertEqual("fix", kind)
        self.assertEqual("samsung", scope)
        self.assertEqual("Read OEM timer custom views", clean)

        kind2, scope2, clean2 = grn.parse_conventional("Fix runtime crash vectors, and bump to v7.9.1")
        self.assertIsNone(kind2)
        self.assertIsNone(scope2)
        self.assertEqual("Fix runtime crash vectors", clean2)

    def test_login_from_noreply_email(self) -> None:
        self.assertEqual(
            "ChargedHat42838",
            grn.login_from_email("205236751+ChargedHat42838@users.noreply.github.com"),
        )
        self.assertEqual("fengfrw", grn.login_from_email("fengfrw@users.noreply.github.com"))
        self.assertIsNone(grn.login_from_email("dev@example.com"))

    def test_detect_area_and_category(self) -> None:
        vol_files = (
            "app/src/main/java/com/agupta07505/smartisland/util/VolumeEventMonitor.kt",
            "app/src/main/java/com/agupta07505/smartisland/ui/expanded/VolumeExpanded.kt",
        )
        self.assertEqual("volume_media", grn.detect_area("Add volume progress indicator", "", vol_files, None))
        self.assertEqual("highlight", grn.classify_category("feat", "Add volume progress indicator", vol_files))

        ci_files = (".github/workflows/release.yml", "settings.gradle.kts")
        self.assertEqual("build_ci", grn.detect_area("Upgrade workflows", "", ci_files, "ci"))
        self.assertEqual("build", grn.classify_category("ci", "Upgrade workflows", ci_files))

        tidy_files = ("app/src/main/java/com/agupta07505/smartisland/util/IdleWidgetData.kt",)
        self.assertEqual("internal", grn.classify_category(None, "Use IdleWidgetData log tag", tidy_files))

    def test_parse_changelog_section_reads_target_version_only(self) -> None:
        sample = """# Changelog

## [7.9.2] - 2026-12-13

### Fixed
- Fixed Samsung Clock timer showing `00:00`.
- Fixed Samsung Music detection.
- Bumped application version to `v7.9.2` (`versionCode = 12`).

## [7.9.1] - 2026-12-13

### Fixed
- Guarded background monitors.
"""
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "CHANGELOG.md"
            path.write_text(sample, encoding="utf-8")
            bullets = grn.parse_changelog_section(path, "7.9.2")
            self.assertEqual(
                [
                    "Fixed Samsung Clock timer showing `00:00`",
                    "Fixed Samsung Music detection",
                ],
                bullets,
            )

    def test_build_release_notes_follows_archivetune_structure(self) -> None:
        commits = [
            grn.CommitInfo(
                sha="aaa111",
                author_name="Atharv",
                author_email="atharv@example.com",
                subject="Add volume indicator",
                body="- Added slider\n- Added mute toggle",
                files=("VolumeEventMonitor.kt",),
                pr_number=183,
                kind="feat",
                clean_subject="Add volume indicator",
                area="volume_media",
                category="highlight",
            ),
            grn.CommitInfo(
                sha="bbb222",
                author_name="Animesh",
                author_email="animesh@example.com",
                subject="fix(samsung): detect Samsung Music",
                body="",
                files=("NotificationFilter.kt",),
                pr_number=188,
                kind="fix",
                scope="samsung",
                clean_subject="Detect Samsung Music",
                area="volume_media",
                category="fix",
            ),
            grn.CommitInfo(
                sha="ccc333",
                author_name="Animesh",
                author_email="animesh@example.com",
                subject="ci: upgrade workflows to Node 24",
                body="",
                files=(".github/workflows/build.yml",),
                kind="ci",
                clean_subject="Upgrade workflows to Node 24",
                area="build_ci",
                category="build",
            ),
        ]
        identities = {
            "atharv@example.com": grn.AuthorIdentity("Atharv", "atharv@example.com", "virtual-atharvv"),
            "animesh@example.com": grn.AuthorIdentity("Animesh", "animesh@example.com", "agupta07505"),
        }
        prs = [
            grn.PullRequestInfo(188, "Samsung fixes", "agupta07505", "https://example.com/188"),
            grn.PullRequestInfo(183, "Volume control", "virtual-atharvv", "https://example.com/183"),
        ]

        out = grn.build_release_notes(
            repo="agupta07505/SmartIsland",
            version="7.9.2",
            apk_name="SmartIsland-v7.9.2.apk",
            from_ref="v7.9.0",
            to_ref="HEAD",
            commits=commits,
            prs=prs,
            identities=identities,
            changelog_bullets=["Fixed Samsung Clock timer showing `00:00`"],
        )

        self.assertIn("# Smart Island v7.9.2", out)
        self.assertIn("## ✨ Highlights", out)
        self.assertIn("### 🎛️ Volume, Audio & Media Controls", out)
        self.assertIn("## 🛠️ Stability & Bug Fixes", out)
        self.assertIn("## 🔀 Pull Request Highlights", out)
        self.assertIn("## 🧱 Build & Tooling", out)
        self.assertIn("## ❤️ Contributors", out)
        self.assertIn("@virtual-atharvv", out)
        self.assertIn("@agupta07505", out)
        self.assertIn("https://github.com/agupta07505/SmartIsland/compare/v7.9.0...v7.9.2", out)


if __name__ == "__main__":
    unittest.main()
