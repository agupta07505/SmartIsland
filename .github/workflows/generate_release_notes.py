#!/usr/bin/env python3
"""
Generate structured GitHub release notes for Smart Island in the ArchiveTune release format.

Combines git commit history, changed file subsystems, merged Pull Requests, GitHub contributor
handles, and optional curated entries from CHANGELOG.md with zero third-party dependencies.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass, field
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import urllib.error
import urllib.request

DEFAULT_REPO = "agupta07505/SmartIsland"
CONVENTIONAL_PREFIX_RE = re.compile(
    r"^(feat|fix|docs|style|refactor|perf|test|build|ci|chore|revert|i18n)"
    r"(?:\(([a-zA-Z0-9_.,/\-]+)\))?(!)?:\s*(.+)$",
    re.IGNORECASE,
)
MERGE_PR_RE = re.compile(r"^Merge pull request #(\d+)\b", re.IGNORECASE)
PR_SUFFIX_RE = re.compile(r"\s*\(#(\d+)\)\s*$")
NOREPLY_RE = re.compile(r"^(?:\d+\+)?([A-Za-z0-9-]+)@users\.noreply\.github\.com$")
CO_AUTHOR_RE = re.compile(r"^Co-authored-by:\s*(.+?)\s*<([^>]+)>\s*$", re.IGNORECASE | re.MULTILINE)
SEMVER_TAG_RE = re.compile(r"^v\d+\.\d+\.\d+")

NOISE_COMMIT_RE = re.compile(
    r"^(?:"
    r"chore\(release\):|"
    r"bump version\b|"
    r"update version code\b|"
    r"merge\s+(?:remote-tracking\s+)?branch\b|"
    r"prepare\s+smart\s+island\s+v?\d+\.\d+"
    r")",
    re.IGNORECASE,
)

HIGHLIGHT_AREAS: list[tuple[str, str, str]] = [
    (
        "volume_media",
        "### 🎛️ Volume, Audio & Media Controls",
        "Playback controls, audio telemetry, and media session handling updates.",
    ),
    (
        "ui_layout",
        "### 🎨 Interface, Layouts & Appearance",
        "Visual layout adjustments, pill geometry fixes, and customization refinements.",
    ),
    (
        "clocks_live",
        "### ⏱️ Timers, Clocks & Live Activities",
        "Countdown precision, stopwatch state tracking, and live system event handling.",
    ),
    (
        "notifications_calls",
        "### 🔔 Notifications, Calls & Interactions",
        "Notification routing, calling experiences, and inline interactive controls.",
    ),
    (
        "widgets_utils",
        "### 🧭 Idle Widgets, Quick Launch & Utilities",
        "Idle cutout widgets, launcher tools, and companion utilities.",
    ),
    (
        "i18n",
        "### 🌐 Localization & Translations",
        "Updated localized strings and translation maintenance across supported languages.",
    ),
]

SUBSYSTEM_LABELS: dict[str, str] = {
    "volume_media": "Audio, Volume & Media",
    "ui_layout": "UI, Layouts & Appearance",
    "clocks_live": "Timers, Clocks & Live Events",
    "notifications_calls": "Notifications, Calls & Overlay",
    "widgets_utils": "Widgets & Utilities",
    "i18n": "Localization",
    "build_ci": "Build, CI & Tooling",
}


@dataclass(frozen=True)
class CommitInfo:
    sha: str
    author_name: str
    author_email: str
    subject: str
    body: str
    files: tuple[str, ...] = ()
    pr_number: int | None = None
    co_authors: tuple[tuple[str, str], ...] = ()
    kind: str = ""
    scope: str | None = None
    clean_subject: str = ""
    area: str = ""
    category: str = ""


@dataclass(frozen=True)
class PullRequestInfo:
    number: int
    title: str
    author_login: str
    url: str


@dataclass
class AuthorIdentity:
    name: str
    email: str
    login: str | None = None

    @property
    def display(self) -> str:
        if self.login:
            return f"@{self.login}"
        return self.name


def run_git(args: list[str], cwd: Path) -> str:
    proc = subprocess.run(
        ["git", *args],
        cwd=str(cwd),
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        return ""
    return proc.stdout


def parse_version(raw: str) -> str:
    return raw.strip().lstrip("vV")


def detect_previous_tag(version_tag: str, to_ref: str, cwd: Path) -> str:
    """Return the nearest reachable release tag older than version_tag."""
    out = run_git(["tag", "--merged", to_ref, "--list", "v*", "--sort=-v:refname"], cwd)
    tags = [line.strip() for line in out.splitlines() if line.strip()]
    for tag in tags:
        if tag == version_tag:
            continue
        if SEMVER_TAG_RE.match(tag):
            return tag
    # Fall back to any v* tag on the repo if none are merged into HEAD.
    all_tags = run_git(["tag", "--list", "v*", "--sort=-v:refname"], cwd).splitlines()
    for tag in all_tags:
        tag = tag.strip()
        if tag and tag != version_tag:
            return tag
    # Fall back to root commit.
    roots = run_git(["rev-list", "--max-parents=0", to_ref], cwd).splitlines()
    return roots[-1].strip() if roots else to_ref


def parse_conventional(subject: str) -> tuple[str | None, str | None, str]:
    stripped = PR_SUFFIX_RE.sub("", subject).strip()
    m = CONVENTIONAL_PREFIX_RE.match(stripped)
    if not m:
        return None, None, format_sentence(stripped)
    kind = m.group(1).lower()
    scope = m.group(2)
    rest = m.group(4).strip()
    return kind, scope, format_sentence(rest)


def format_sentence(text: str) -> str:
    text = text.strip().rstrip(".")
    text = re.sub(r",?\s+and\s+bump(?:\s+version)?\s+to\s+v?\d+\.\d+\.\d+$", "", text, flags=re.IGNORECASE)
    if not text:
        return ""
    return text[0].upper() + text[1:]


def extract_body_bullets(body: str, limit: int = 4) -> list[str]:
    bullets: list[str] = []
    for raw_line in body.splitlines():
        line = raw_line.strip()
        if not line or CO_AUTHOR_RE.match(line):
            continue
        if line.startswith(("- ", "* ")):
            cleaned = line[2:].strip().rstrip(".")
            if cleaned and not NOISE_COMMIT_RE.match(cleaned):
                bullets.append(format_sentence(cleaned))
        if len(bullets) >= limit:
            break
    return bullets


def detect_area(subject: str, body: str, files: tuple[str, ...], scope: str | None) -> str:
    haystack = f"{scope or ''} {subject} {body}".lower()
    paths = [f.lower() for f in files]

    # Localization
    if scope in {"i18n", "l10n"} or "translate" in haystack or "libretranslate" in haystack:
        return "i18n"
    if paths and all(
        "res/values-" in p or "translate_strings.py" in p or "run-translations" in p
        for p in paths
    ):
        return "i18n"

    # Build / CI / docs
    if paths and all(
        p.startswith((".github/", "scripts/", "gradle/", "docs/", ".gitignore"))
        or p.endswith(("build.gradle.kts", "settings.gradle.kts", ".md", "gradlew", ".bat", ".ps1"))
        for p in paths
    ):
        return "build_ci"

    # Volume, audio & music
    if any(
        kw in haystack
        for kw in ("volume", "music", "lyrics", "media", "audio", "playback", "sound", "mute")
    ) or any("volume" in p or "music" in p or "media" in p or "audio" in p or "lyrics" in p for p in paths):
        if not any("overlaytouchable" in p for p in paths) or "volume" in haystack or "music" in haystack:
            return "volume_media"

    # Timers, stopwatches & clocks
    if any(
        kw in haystack
        for kw in ("timer", "stopwatch", "clock", "recording", "chronometer", "hotspot", "navigation", "liveactivity")
    ) or any("timer" in p or "clock" in p or "stopwatch" in p or "recording" in p for p in paths):
        return "clocks_live"

    # Idle widgets & launcher
    if any(
        kw in haystack for kw in ("widget", "launcher", "utility", "utilities", "pinned", "faceid", "face id")
    ) or any("idlewidget" in p or "launcher" in p or "utility" in p or "pinned" in p for p in paths):
        return "widgets_utils"

    # UI, layouts & themes
    if any(
        kw in haystack
        for kw in (
            "ui", "layout", "pill", "cutout", "landscape", "theme", "glass", "status bar",
            "statusbar", "icon", "pulse", "morph", "settings", "terminology", "color studio",
        )
    ) or any("/ui/" in p or "collapsedslot" in p or "pulsemorph" in p or "edgepulse" in p for p in paths):
        return "ui_layout"

    # Notifications, calls & overlay
    if any(
        kw in haystack
        for kw in ("notification", "call", "voip", "transfer", "reply", "shade", "overlay", "tile", "crash")
    ) or any("notification" in p or "overlay" in p or "call" in p or "service/" in p for p in paths):
        return "notifications_calls"

    if paths and any("res/values" in p for p in paths):
        return "i18n"
    return "notifications_calls"


def classify_category(kind: str | None, subject: str, files: tuple[str, ...]) -> str:
    low = subject.lower()
    paths = [f.lower() for f in files]

    if kind in {"build", "ci", "chore", "docs", "style"}:
        return "build"
    if kind in {"test"} or (paths and all("src/test/" in p or "golden" in p for p in paths)):
        return "internal"
    if kind == "refactor" or re.search(r"\b(log tag|file scope|unused|cleanup|tidy|rename)\b", low):
        return "internal"
    if kind == "perf" or any(
        kw in low for kw in ("crash", "runtime exception", "leak", "watchdog", "memory", "guard")
    ):
        return "perf"
    if kind == "fix" or re.search(r"\b(fix(?:e[ds])?|prevent|resolve[ds]?|repair|bug|swap)\b", low):
        return "fix"
    if kind in {"feat", "i18n"} or re.search(
        r"\b(add|added|implement|support|redesign|rework|improve|enhance|morph)\b", low
    ):
        return "highlight"
    if paths and all(p.startswith((".github/", "scripts/")) or p.endswith(".md") for p in paths):
        return "build"
    return "internal"


def parse_commits(from_ref: str, to_ref: str, cwd: Path) -> list[CommitInfo]:
    """Read non-merge commits and changed files in one git invocation."""
    rev_range = f"{from_ref}..{to_ref}" if from_ref != to_ref else to_ref
    raw_log = run_git(
        ["log", "--no-merges", "--format=%H%x1f%an%x1f%ae%x1f%s%x1f%b%x1e", rev_range],
        cwd,
    )
    if not raw_log.strip():
        return []

    raw_files = run_git(
        ["log", "--no-merges", "--name-only", "--format=COMMIT:%H", rev_range],
        cwd,
    )
    files_by_sha: dict[str, list[str]] = {}
    current_sha = ""
    for line in raw_files.splitlines():
        if line.startswith("COMMIT:"):
            current_sha = line[len("COMMIT:") :].strip()
            files_by_sha.setdefault(current_sha, [])
        elif line.strip() and current_sha:
            files_by_sha[current_sha].append(line.strip())

    # Capture PR associations from merge commits chronologically so direct feature PRs
    # claim their commits before a downstream branch merge (e.g. dev -> main) runs.
    merge_raw = run_git(["log", "--merges", "--reverse", "--format=%H%x1f%s", rev_range], cwd)
    pr_by_child_sha: dict[str, int] = {}
    for line in merge_raw.splitlines():
        if "\x1f" not in line:
            continue
        merge_sha, merge_subj = line.split("\x1f", 1)
        m = MERGE_PR_RE.match(merge_subj.strip())
        if not m:
            continue
        # Only inherit commits directly from topic-branch PR merges; branch merges like
        # "Merge pull request #187 from owner/dev" stay in Pull Request Highlights via merge commits.
        if re.search(r"\bfrom\s+[^/]+/(?:dev|main)\b", merge_subj, re.IGNORECASE):
            continue
        pr_num = int(m.group(1))
        child_shas = run_git(["log", "--no-merges", "--format=%H", f"{merge_sha}^1..{merge_sha}^2"], cwd)
        for child_sha in child_shas.splitlines():
            sha = child_sha.strip()
            if sha and sha not in pr_by_child_sha:
                pr_by_child_sha[sha] = pr_num

    commits: list[CommitInfo] = []
    for record in raw_log.split("\x1e"):
        record = record.strip("\n")
        if not record:
            continue
        parts = record.split("\x1f", 4)
        if len(parts) < 4:
            continue
        sha, author_name, author_email, subject = parts[:4]
        body = parts[4] if len(parts) > 4 else ""
        subject = subject.strip()
        if NOISE_COMMIT_RE.match(subject):
            continue
        pr_num = pr_by_child_sha.get(sha.strip())
        if pr_num is None:
            m = PR_SUFFIX_RE.search(subject)
            if m:
                pr_num = int(m.group(1))
        co_authors = tuple((m.group(1).strip(), m.group(2).strip()) for m in CO_AUTHOR_RE.finditer(body))
        files = tuple(files_by_sha.get(sha.strip(), ()))
        kind, scope, clean_subject = parse_conventional(subject)
        area = detect_area(subject, body, files, scope)
        category = classify_category(kind, subject, files)
        commits.append(
            CommitInfo(
                sha=sha.strip(),
                author_name=author_name.strip(),
                author_email=author_email.strip(),
                subject=subject,
                body=body.strip(),
                files=files,
                pr_number=pr_num,
                co_authors=co_authors,
                kind=kind or "",
                scope=scope,
                clean_subject=clean_subject,
                area=area,
                category=category,
            )
        )
    return commits


def extract_merge_pr_numbers(from_ref: str, to_ref: str, cwd: Path) -> list[int]:
    rev_range = f"{from_ref}..{to_ref}" if from_ref != to_ref else to_ref
    raw = run_git(["log", "--merges", "--format=%s", rev_range], cwd)
    nums: list[int] = []
    for line in raw.splitlines():
        m = MERGE_PR_RE.match(line.strip())
        if m:
            nums.append(int(m.group(1)))
    return nums


def github_get_json(path: str, token: str | None) -> dict | list | None:
    url = f"https://api.github.com{path}"
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "SmartIsland-ReleaseNotes-Generator",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=8) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except (urllib.error.URLError, TimeoutError, ValueError):
        return None


def login_from_email(email: str) -> str | None:
    m = NOREPLY_RE.match(email.strip())
    return m.group(1) if m else None


def resolve_identities_and_prs(
    commits: list[CommitInfo],
    merge_pr_numbers: list[int],
    repo: str,
    token: str | None,
    use_api: bool = True,
) -> tuple[dict[str, AuthorIdentity], list[PullRequestInfo]]:
    identities: dict[str, AuthorIdentity] = {}
    name_to_login: dict[str, str] = {}

    def register_author(name: str, email: str, sha: str | None) -> AuthorIdentity:
        key = email.lower() or name.lower()
        existing = identities.get(key)
        if existing is not None:
            return existing
        login = login_from_email(email)
        if not login and use_api and sha and repo:
            data = github_get_json(f"/repos/{repo}/commits/{sha}", token)
            if isinstance(data, dict):
                gh_author = data.get("author")
                if isinstance(gh_author, dict) and gh_author.get("login"):
                    login = gh_author["login"]
        identity = AuthorIdentity(name=name, email=email, login=login)
        identities[key] = identity
        if login:
            name_to_login.setdefault(name.lower(), login)
        return identity

    for commit in commits:
        register_author(commit.author_name, commit.author_email, commit.sha)
        for co_name, co_email in commit.co_authors:
            register_author(co_name, co_email, None)

    pr_numbers = sorted(
        {num for num in merge_pr_numbers if num > 0}
        | {c.pr_number for c in commits if c.pr_number is not None},
        reverse=True,
    )
    prs: list[PullRequestInfo] = []
    if use_api and repo:
        for pr_num in pr_numbers:
            data = github_get_json(f"/repos/{repo}/pulls/{pr_num}", token)
            if not isinstance(data, dict):
                continue
            title = (data.get("title") or "").strip()
            user = data.get("user") or {}
            login = (user.get("login") or "").strip() if isinstance(user, dict) else ""
            if not title or not login:
                continue
            html_url = data.get("html_url") or f"https://github.com/{repo}/pull/{pr_num}"
            prs.append(PullRequestInfo(number=pr_num, title=title, author_login=login, url=html_url))
            # Backfill commit author logins from PR if email lookup missed an alias.
            for ident in identities.values():
                if not ident.login and ident.name.lower() == login.lower():
                    ident.login = login

    # Fallback name-to-login propagation for aliases sharing name.
    for ident in identities.values():
        if not ident.login and ident.name.lower() in name_to_login:
            ident.login = name_to_login[ident.name.lower()]

    return identities, prs


def format_contributors_line(
    handles: list[str], label: str = "Contributor"
) -> str:
    unique = []
    seen = set()
    for handle in handles:
        if handle and handle not in seen:
            seen.add(handle)
            unique.append(handle)
    if not unique:
        return ""
    title = f"{label}s" if len(unique) > 1 or label == "Contributors" else label
    return f"**{title}:** {' '.join(unique)}"


def author_handle_for(commit: CommitInfo, identities: dict[str, AuthorIdentity]) -> str:
    key = commit.author_email.lower() or commit.author_name.lower()
    ident = identities.get(key)
    return ident.display if ident else commit.author_name


def parse_changelog_section(changelog_path: Path, version: str) -> list[str]:
    """Read bullet lines under ## [<version>] from CHANGELOG.md if present."""
    if not changelog_path.is_file():
        return []
    text = changelog_path.read_text(encoding="utf-8", errors="replace")
    header_re = re.compile(rf"^##\s+\[?{re.escape(version)}\]?(?:\s+-.*)?$")
    lines = text.splitlines()
    capture = False
    bullets: list[str] = []
    for line in lines:
        if line.startswith("## "):
            if capture:
                break
            if header_re.match(line.strip()):
                capture = True
            continue
        if capture and line.strip().startswith(("- ", "* ")):
            item = line.strip()[2:].strip()
            if item and not re.match(r"^bumped application version\b", item, re.IGNORECASE):
                bullets.append(item.rstrip("."))
    return bullets


def build_release_notes(
    repo: str,
    version: str,
    apk_name: str,
    from_ref: str,
    to_ref: str,
    commits: list[CommitInfo],
    prs: list[PullRequestInfo],
    identities: dict[str, AuthorIdentity],
    changelog_bullets: list[str],
) -> str:
    version_clean = parse_version(version)
    version_tag = f"v{version_clean}"

    # Group commits by category & subsystem.
    highlight_commits: dict[str, list[CommitInfo]] = {}
    perf_commits: list[CommitInfo] = []
    fix_commits: dict[str, list[CommitInfo]] = {}
    internal_commits: list[CommitInfo] = []
    build_commits: list[CommitInfo] = []

    for commit in commits:
        if commit.category == "build" or commit.area == "build_ci":
            build_commits.append(commit)
        elif commit.category == "internal":
            internal_commits.append(commit)
        elif commit.category == "perf":
            perf_commits.append(commit)
        elif commit.category == "fix":
            fix_commits.setdefault(commit.area, []).append(commit)
        else:
            highlight_commits.setdefault(commit.area, []).append(commit)

    # Fallback: if CHANGELOG.md has notes and git history has zero feature commits, surface them in fixes/highlights.
    lines: list[str] = []
    lines.append(f"# Smart Island {version_tag}")
    lines.append("")
    lines.append(
        f"**Smart Island {version_tag}** delivers a lightweight, privacy-conscious Dynamic Island experience "
        "for Android with glanceable notifications, playback controls, timers, calls, system events, and quick utilities."
    )
    if changelog_bullets:
        lines.append("")
        lines.append("Key highlights in this release:")
        for bullet in changelog_bullets[:5]:
            lines.append(f"- {bullet}.")
    lines.append("")
    lines.append("---")

    # ── Highlights ───────────────────────────────────────────────────
    rendered_highlights: list[str] = []
    for area_key, heading, lead in HIGHLIGHT_AREAS:
        area_commits = highlight_commits.get(area_key, [])
        if not area_commits:
            continue
        sec: list[str] = [heading, "", lead, ""]
        contributors: list[str] = []
        for commit in area_commits:
            sec.append(f"- {commit.clean_subject}.")
            for sub in extract_body_bullets(commit.body, limit=4):
                sec.append(f"  - {sub}.")
            contributors.append(author_handle_for(commit, identities))
            for co_name, co_email in commit.co_authors:
                co_ident = identities.get(co_email.lower() or co_name.lower())
                contributors.append(co_ident.display if co_ident else co_name)
        contrib_line = format_contributors_line(contributors)
        if contrib_line:
            sec.extend(["", contrib_line])
        sec.extend(["", "---"])
        rendered_highlights.append("\n".join(sec))

    if rendered_highlights:
        lines.extend(["", "## ✨ Highlights", ""])
        lines.append("\n\n".join(rendered_highlights))

    # ── Performance & Stability ──────────────────────────────────────
    if perf_commits:
        lines.extend(["", "## ⚡ Performance & Stability", ""])
        for commit in perf_commits:
            lines.append(f"- {commit.clean_subject}.")
            for sub in extract_body_bullets(commit.body, limit=3):
                lines.append(f"  - {sub}.")
        lines.extend(["", "---"])

    # ── Stability & Bug Fixes ────────────────────────────────────────
    if fix_commits:
        lines.extend(["", "## 🛠️ Stability & Bug Fixes", ""])
        for area_key, _, _ in HIGHLIGHT_AREAS:
            area_fixes = fix_commits.get(area_key, [])
            if not area_fixes:
                continue
            label = SUBSYSTEM_LABELS.get(area_key, "General")
            lines.extend([f"### {label}", ""])
            for commit in area_fixes:
                lines.append(f"- {commit.clean_subject}.")
                for sub in extract_body_bullets(commit.body, limit=3):
                    lines.append(f"  - {sub}.")
            lines.append("")
        lines.append("---")

    # ── Internal Improvements ────────────────────────────────────────
    if internal_commits:
        lines.extend(["", "## ♻️ Internal Improvements", ""])
        for commit in internal_commits:
            lines.append(f"- {commit.clean_subject}.")
        lines.extend(["", "---"])

    # ── Pull Request Highlights ──────────────────────────────────────
    if prs:
        lines.extend(["", "## 🔀 Pull Request Highlights", ""])
        prs_by_author: dict[str, list[PullRequestInfo]] = {}
        for pr in prs:
            prs_by_author.setdefault(pr.author_login, []).append(pr)
        for login, user_prs in prs_by_author.items():
            lines.append(f"- **@{login}:**")
            for pr in user_prs:
                lines.append(f"  - {format_sentence(pr.title)} (#{pr.number}).")
        lines.extend(["", "---"])

    # ── Build & Tooling ──────────────────────────────────────────────
    if build_commits:
        lines.extend(["", "## 🧱 Build & Tooling", ""])
        build_contribs: list[str] = []
        for commit in build_commits:
            lines.append(f"- {commit.clean_subject}.")
            build_contribs.append(author_handle_for(commit, identities))
        contrib_line = format_contributors_line(build_contribs, label="Contributors")
        if contrib_line:
            lines.extend(["", contrib_line])
        lines.extend(["", "---"])

    # ── Contributors ─────────────────────────────────────────────────
    contrib_areas: dict[str, set[str]] = {}
    contrib_prs: dict[str, list[int]] = {}
    for commit in commits:
        handle = author_handle_for(commit, identities)
        contrib_areas.setdefault(handle, set()).add(SUBSYSTEM_LABELS.get(commit.area, "Core"))
        if commit.pr_number is not None:
            contrib_prs.setdefault(handle, [])
            if commit.pr_number not in contrib_prs[handle]:
                contrib_prs[handle].append(commit.pr_number)
    for pr in prs:
        handle = f"@{pr.author_login}"
        contrib_areas.setdefault(handle, set())
        contrib_prs.setdefault(handle, [])
        if pr.number not in contrib_prs[handle]:
            contrib_prs[handle].append(pr.number)

    all_handles = list(contrib_areas.keys())
    if all_handles:
        lines.extend(["", "## ❤️ Contributors", "", f"Thank you to everyone who contributed to Smart Island {version_tag}:", ""])
        for handle in all_handles:
            areas_str = ", ".join(sorted(contrib_areas[handle])) if contrib_areas[handle] else "Pull request contributions"
            pr_list = sorted(contrib_prs.get(handle, []))
            pr_suffix = f" ({', '.join(f'#{n}' for n in pr_list)})" if pr_list else ""
            lines.append(f"- **{handle}** — {areas_str}{pr_suffix}")
        lines.extend(["", " · ".join(all_handles), "", "---"])

    # ── Download & Install ───────────────────────────────────────────
    lines.extend(
        [
            "",
            "## 📦 Download & Install",
            "",
            f"Download the signed Android APK: **[{apk_name}](https://github.com/{repo}/releases/download/{version_tag}/{apk_name})**",
            "",
            "- Minimum Android version: **Android 8.0 (API 26)**.",
            "- Install the APK and allow installation from your browser or file manager if prompted.",
            "- Grant the requested Overlay / Accessibility and Notification Listener permissions in setup.",
            "",
            "### Project Links",
            "",
            f"[Features & Setup](https://github.com/{repo}#readme) · "
            f"[Privacy Policy](https://github.com/{repo}/blob/main/PRIVACY.md) · "
            f"[Report a Bug](https://github.com/{repo}/issues/new?template=bug_report.md) · "
            f"[Request a Feature](https://github.com/{repo}/issues/new?template=feature_request.md)",
            "",
            "---",
            "",
            "## 📋 Full Changelog",
            "",
            f"**Full Changelog:** https://github.com/{repo}/compare/{from_ref}...{version_tag}",
            "",
        ]
    )

    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Generate ArchiveTune-formatted release notes.")
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY", DEFAULT_REPO))
    parser.add_argument("--version", required=True, help="Release version (e.g. 7.9.2 or v7.9.2)")
    parser.add_argument("--apk-name", default="", help="APK filename (defaults to SmartIsland-v<version>.apk)")
    parser.add_argument("--from-ref", default="", help="Starting tag/commit (auto-detected if empty)")
    parser.add_argument("--to-ref", default="HEAD", help="Ending commit/ref (default: HEAD)")
    parser.add_argument("--output", default="", help="Optional output file path (prints to stdout if empty)")
    parser.add_argument("--no-api", action="store_true", help="Skip GitHub REST API lookups (use local git metadata only)")
    args = parser.parse_args(argv)

    cwd = Path.cwd()
    version_clean = parse_version(args.version)
    version_tag = f"v{version_clean}"
    apk_name = args.apk_name or f"SmartIsland-{version_tag}.apk"
    from_ref = args.from_ref or detect_previous_tag(version_tag, args.to_ref, cwd)

    commits = parse_commits(from_ref, args.to_ref, cwd)
    merge_pr_numbers = extract_merge_pr_numbers(from_ref, args.to_ref, cwd)
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    identities, prs = resolve_identities_and_prs(
        commits=commits,
        merge_pr_numbers=merge_pr_numbers,
        repo=args.repo,
        token=token,
        use_api=not args.no_api,
    )
    changelog_bullets = parse_changelog_section(cwd / "CHANGELOG.md", version_clean)

    markdown = build_release_notes(
        repo=args.repo,
        version=version_clean,
        apk_name=apk_name,
        from_ref=from_ref,
        to_ref=args.to_ref,
        commits=commits,
        prs=prs,
        identities=identities,
        changelog_bullets=changelog_bullets,
    )

    if args.output:
        Path(args.output).write_text(markdown, encoding="utf-8")
    else:
        sys.stdout.write(markdown)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
