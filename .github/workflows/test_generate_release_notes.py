#!/usr/bin/env python3
"""Unit tests for .github/workflows/generate_release_notes.py."""

import sys
import tempfile
from pathlib import Path
import unittest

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
        self.assertEqual("volume_media", grn.detect_area("Add volume progress indicator", "", vol_files, None, "feat"))
        self.assertEqual("highlight", grn.classify_category("feat", "Add volume progress indicator", vol_files))

        blur_files = ("app/src/main/java/com/agupta07505/smartisland/service/OverlayBlurWindow.kt",)
        self.assertEqual(
            "ui_layout",
            grn.detect_area(
                "feat(overlay): integrate native Window.setBackgroundBlurRadius behind expanded island",
                "Without requiring MediaProjection.",
                blur_files,
                "overlay",
                "feat",
            ),
        )

        # i18n kind with locale scope must not fall into volume_media even if VolumeExpanded.kt changed.
        self.assertEqual(
            "i18n",
            grn.detect_area("i18n(tr): move remaining hardcoded UI strings to resources", "", vol_files, "tr", "i18n"),
        )

        # Bug fixes stay in "fix" even when mentioning crashes or guards.
        self.assertEqual("fix", grn.classify_category("fix", "fix(stability): prevent media crashes", vol_files))
        self.assertEqual("perf", grn.classify_category("perf", "perf(blur): optimize blur updates", blur_files))

        ci_files = (".github/workflows/release.yml", "settings.gradle.kts")
        self.assertEqual("build_ci", grn.detect_area("Upgrade workflows", "", ci_files, "ci", "ci"))
        self.assertEqual("build", grn.classify_category("ci", "Upgrade workflows", ci_files))

        tidy_files = ("app/src/main/java/com/agupta07505/smartisland/util/IdleWidgetData.kt",)
        self.assertEqual("internal", grn.classify_category(None, "Use IdleWidgetData log tag", tidy_files))

    def test_filter_reverted_commits_cancels_pairs_and_preserves_reapplied(self) -> None:
        feat = grn.CommitInfo("1111111aaaa", "A", "a@x", 'feat(x): thing', "")
        revert = grn.CommitInfo("2222222bbbb", "A", "a@x", 'Revert "feat(x): thing"', "This reverts commit 1111111aaaa.")
        other = grn.CommitInfo("3333333cccc", "A", "a@x", "fix(y): keep me", "")
        # Newest-to-oldest order
        self.assertEqual([other], grn.filter_reverted_commits([other, revert, feat]))

        # Revert-of-a-revert preserves the original feature.
        reapply = grn.CommitInfo(
            "4444444dddd",
            "A",
            "a@x",
            'Revert "Revert \\"feat(x): thing\\""',
            "This reverts commit 2222222bbbb.",
        )
        self.assertEqual([other, feat], grn.filter_reverted_commits([reapply, other, revert, feat]))

        # Reverting a commit outside the range stays visible.
        old_revert = grn.CommitInfo("5555555eeee", "A", "a@x", 'Revert "old"', "This reverts commit deadbeef1234.")
        self.assertEqual([old_revert, other], grn.filter_reverted_commits([old_revert, other]))

    def test_format_contributors_line_no_double_plural(self) -> None:
        self.assertEqual("**Contributor:** @solo", grn.format_contributors_line(["@solo"], label="Contributors"))
        self.assertEqual("**Contributor:** @solo", grn.format_contributors_line(["@solo", "@solo"]))
        self.assertEqual("**Contributors:** @a @b", grn.format_contributors_line(["@a", "@b"]))

    def test_extract_body_bullets_stops_at_testing_and_keeps_issue_lines(self) -> None:
        body = (
            "P0 FIXES\n\n"
            "#171, #148: Fixed mirror-mode notification sound.\n"
            "- Added channel vibration support.\n"
            "#169: Fixed stuck Uber cards.\n\n"
            "Tests:\n"
            "- Ran full suite.\n"
        )
        self.assertEqual(
            [
                "#171, #148: Fixed mirror-mode notification sound",
                "#169: Fixed stuck Uber cards",
            ],
            grn.extract_body_bullets(body, limit=6),
        )
        self.assertEqual("(#165 already fixed.)", grn.ensure_period("(#165 already fixed.)"))
        self.assertEqual("Added foo.", grn.ensure_period("Added foo"))

    def test_parse_changelog_section_reads_top_level_bullets_only(self) -> None:
        sample = """# Changelog

## [7.9.3] - 2027-01-02

### Added
- **Native blur**: added cross-window blur.
  - Indented sub-bullet should not be flattened.
- Bumped application version to `v7.9.3` (`versionCode = 13`).

## [7.9.2] - 2026-12-13

### Fixed
- Old bullet.
"""
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "CHANGELOG.md"
            path.write_text(sample, encoding="utf-8")
            bullets = grn.parse_changelog_section(path, "7.9.3")
            self.assertEqual(["**Native blur**: added cross-window blur"], bullets)

    def test_build_release_notes_structure(self) -> None:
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
            version="7.9.3",
            apk_name="SmartIsland-v7.9.3.apk",
            from_ref="v7.9.2",
            to_ref="HEAD",
            commits=commits,
            prs=prs,
            identities=identities,
            changelog_bullets=["Fixed Samsung Clock timer showing `00:00`"],
        )

        self.assertIn("# Smart Island v7.9.3", out)
        self.assertIn("## ✨ Highlights", out)
        self.assertIn("### 🎛️ Volume, Audio & Media Controls", out)
        self.assertIn("## 🛠️ Stability & Bug Fixes", out)
        self.assertIn("## 🔀 Pull Request Highlights", out)
        self.assertIn("## 🧱 Build & Tooling", out)
        self.assertNotIn("Contributorss", out)
        self.assertIn("**Contributor:** @agupta07505", out)
        self.assertIn("## ❤️ Contributors", out)
        self.assertIn("@virtual-atharvv", out)
        self.assertIn("@agupta07505", out)
        self.assertIn("https://github.com/agupta07505/SmartIsland/compare/v7.9.2...v7.9.3", out)


if __name__ == "__main__":
    unittest.main()
