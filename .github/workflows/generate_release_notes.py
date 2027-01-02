#!/usr/bin/env python3
"""
Generate structured GitHub release notes for Smart Island.

Combines git commit history (with revert cancellation), changed file subsystems,
merged Pull Requests, GitHub contributor handles, and curated top-level entries
from CHANGELOG.md with zero third-party dependencies.
"""

from __future__ import annotations

import argparse
from collections import Counter
from dataclasses import dataclass
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

DEFAULT_REPO = "agupta07505/SmartIsland"

CONVENTIONAL_PREFIX_RE = re.compile(
    r"^(feat|fix|docs|style|refactor|perf|test|build|ci|chore|revert|i18n|l10n)"
    r"(?:\(([a-zA-Z0-9_.,/\-]+)\))?(!)?:\s*(.+)$",
    re.IGNORECASE,
)
MERGE_PR_RE = re.compile(r"^Merge pull request #(\d+)\s+from\s+([^/\s]+)/(\S+)", re.IGNORECASE)
PR_SUFFIX_RE = re.compile(r"\s*\(#(\d+)\)\s*$")
NOREPLY_RE = re.compile(r"^(?:\d+\+)?([A-Za-z0-9-]+)@users\.noreply\.github\.com$")
CO_AUTHOR_RE = re.compile(r"^Co-authored-by:\s*(.+?)\s*<([^>]+)>\s*$", re.IGNORECASE | re.MULTILINE)
REVERT_SHA_RE = re.compile(r"^This reverts commit ([0-9a-f]{7,40})\.?$", re.IGNORECASE | re.MULTILINE)
REVERT_SUBJECT_RE = re.compile(r'^Revert\s+"(.+)"\s*$')
ISSUE_LINE_RE = re.compile(r"^#\d+(?:\s*,\s*#\d+)*:\s+.+$")
STOP_SECTION_RE = re.compile(
    r"^(?:tests?|testing|code quality|verification|notes?)\s*:?$",
    re.IGNORECASE,
)
TRAILER_RE = re.compile(
    r"^(?:fixes|closes|resolves|refs?|co-authored-by|signed-off-by)\s*[:#]?\s*",
    re.IGNORECASE,
)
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
NOISE_BULLET_RE = re.compile(
    r"^(?:"
    r"tests?\s*:|"
    r"(?:add|added|update|updated)\s+(?:unit\s+)?(?:tests?|assertions?)\b|"
    r"(?:add|assert)\s+[^,;]+\b(?:tests?)\s*\.?$|"
    r"update(?:d)?\s+(?:persisted_preference_keys|settings_defaults\.golden)\b|"
    r"initial full\s+|"
    r"targeted (?:rerun|tests|execution)|"
    r"final full-suite|"
    r"followed existing repository|"
    r"preserved local kodok|"
    r"avoided unrelated changes|"
    r"all \d+ reported issues are addressed|"
    r"bumped application version\b"
    r")",
    re.IGNORECASE,
)

HIGHLIGHT_AREAS: list[tuple[str, str, str]] = [
    (
        "ui_layout",
        "### 🎨 Interface, Layouts & Appearance",
        "Visual layout adjustments, blur effects, pill geometry, and customization updates.",
    ),
    (
        "volume_media",
        "### 🎛️ Volume, Audio & Media Controls",
        "Playback controls, audio telemetry, and media session handling updates.",
    ),
    (
        "clocks_live",
        "### ⏱️ Timers, Clocks & Live Activities",
        "Countdown precision, alarms, stopwatch tracking, and live system event handling.",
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
    "ui_layout": "UI, Layouts & Appearance",
    "volume_media": "Audio, Volume & Media",
    "clocks_live": "Timers, Clocks & Live Events",
    "notifications_calls": "Notifications, Calls & Overlay",
    "widgets_utils": "Widgets & Utilities",
    "i18n": "Localization",
    "build_ci": "Build, CI & Tooling",
}

SCOPE_AREA_MAP: dict[str, str] = {
    "i18n": "i18n",
    "l10n": "i18n",
    "tr": "i18n",
    "es": "i18n",
    "ja": "i18n",
    "pt": "i18n",
    "zh": "i18n",
    "ci": "build_ci",
    "build": "build_ci",
    "docs": "build_ci",
    "release": "build_ci",
    "deps": "build_ci",
    "blur": "ui_layout",
    "ui": "ui_layout",
    "layout": "ui_layout",
    "island": "ui_layout",
    "statusbar": "ui_layout",
    "theme": "ui_layout",
    "cutout": "ui_layout",
    "gesture": "ui_layout",
    "gestures": "ui_layout",
    "volume": "volume_media",
    "media": "volume_media",
    "audio": "volume_media",
    "music": "volume_media",
    "lyrics": "volume_media",
    "playback": "volume_media",
    "alarm": "clocks_live",
    "timer": "clocks_live",
    "stopwatch": "clocks_live",
    "clock": "clocks_live",
    "recording": "clocks_live",
    "hotspot": "clocks_live",
    "navigation": "clocks_live",
    "widget": "widgets_utils",
    "widgets": "widgets_utils",
    "launcher": "widgets_utils",
    "utility": "widgets_utils",
    "utilities": "widgets_utils",
    "faceid": "widgets_utils",
    "notification": "notifications_calls",
    "notifications": "notifications_calls",
    "call": "notifications_calls",
    "calls": "notifications_calls",
    "otp": "notifications_calls",
    "reply": "notifications_calls",
    "transfer": "notifications_calls",
}

SUBJECT_AREA_PATTERNS: list[tuple[str, re.Pattern[str]]] = [
    ("i18n", re.compile(r"\b(?:translat\w*|locali[sz]\w*|libretranslate|strings\.xml|turkish\s+locale)\b")),
    ("ui_layout", re.compile(r"blur|\b(?:ui|layout|pill|cutout|landscape|theme|glass|status\s*bar|statusbar|icon|pulse|morph|settings|terminology|color\s*studio|backdrop|shadow|gesture|gestures|demo\s*tab)\b")),
    ("clocks_live", re.compile(r"\b(?:timer|stopwatch|clock|alarm|recording|chronometer|hotspot|navigation|live\s*activit\w*)\b")),
    ("volume_media", re.compile(r"\b(?:volume|music|lyrics|media|audio|playback|sound|mute)\b")),
    ("widgets_utils", re.compile(r"\b(?:widget|widgets|launcher|utilit(?:y|ies)|pinned|face\s*id|face\s*unlock)\b")),
    ("notifications_calls", re.compile(r"\b(?:notification|notifications|call|calls|voip|transfer|reply|shade|otp|overlay|tile|crash)\b")),
]

BUILD_PATH_PREFIXES = (".github/", "scripts/", "gradle/", "docs/", ".gitignore")
BUILD_PATH_SUFFIXES = ("build.gradle.kts", "settings.gradle.kts", ".md", "gradlew", ".bat", ".ps1")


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
        return f"@{self.login}" if self.login else self.name


def run_git(args: list[str], cwd: Path, warn_on_error: bool = False) -> str:
    proc = subprocess.run(
        ["git", *args],
        cwd=str(cwd),
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        if warn_on_error:
            detail = proc.stderr.strip() or f"exit {proc.returncode}"
            sys.stderr.write(f"warning: git {' '.join(args)} failed: {detail}\n")
        return ""
    return proc.stdout


def parse_version(raw: str) -> str:
    return raw.strip().lstrip("vV")


def ensure_period(text: str) -> str:
    stripped = text.strip()
    if not stripped:
        return ""
    if stripped[-1] in ".!?:" or stripped.endswith((".)", "!)", "?)")):
        return stripped
    return f"{stripped}."


def detect_previous_tag(version_tag: str, to_ref: str, cwd: Path) -> str:
    """Return the nearest reachable semver release tag older than version_tag."""
    for args in (
        ["tag", "--merged", to_ref, "--list", "v*", "--sort=-v:refname"],
        ["tag", "--list", "v*", "--sort=-v:refname"],
    ):
        for line in run_git(args, cwd).splitlines():
            tag = line.strip()
            if tag and tag != version_tag and SEMVER_TAG_RE.match(tag):
                return tag
    roots = run_git(["rev-list", "--max-parents=0", to_ref], cwd).splitlines()
    return roots[-1].strip() if roots else to_ref


def format_sentence(text: str) -> str:
    text = text.strip().rstrip(".")
    text = re.sub(
        r",?\s+and\s+bump(?:\s+version)?\s+to\s+v?\d+\.\d+\.\d+(?:\s*\(build\s+\d+\))?$",
        "",
        text,
        flags=re.IGNORECASE,
    )
    if not text:
        return ""
    return text[0].upper() + text[1:]


def parse_conventional(subject: str) -> tuple[str | None, str | None, str]:
    stripped = PR_SUFFIX_RE.sub("", subject).strip()
    match = CONVENTIONAL_PREFIX_RE.match(stripped)
    if not match:
        return None, None, format_sentence(stripped)
    return match.group(1).lower(), match.group(2), format_sentence(match.group(4))


def extract_body_bullets(body: str, limit: int = 4) -> list[str]:
    """Extract concise user-facing bullets from a commit body, skipping test/meta sections."""
    lines: list[str] = []
    for raw_line in body.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if STOP_SECTION_RE.match(line) or line.lower().startswith("tests:"):
            break
        if CO_AUTHOR_RE.match(line) or TRAILER_RE.match(line):
            continue
        lines.append(line)

    # For multi-issue umbrella commits with `#NNN:` headers, keep the issue summaries
    # so sub-bullets from the first issue do not crowd out later issues.
    issue_headers = [format_sentence(line) for line in lines if ISSUE_LINE_RE.match(line)]
    if len(issue_headers) >= 2:
        return issue_headers[:limit]

    bullets: list[str] = []
    for line in lines:
        candidate = ""
        if line.startswith(("- ", "* ")):
            candidate = line[2:].strip()
        elif ISSUE_LINE_RE.match(line):
            candidate = line
        if not candidate:
            continue
        if NOISE_COMMIT_RE.match(candidate) or NOISE_BULLET_RE.match(candidate):
            continue
        bullets.append(format_sentence(candidate))
        if len(bullets) >= limit:
            break
    return bullets


def _path_area(path: str) -> str | None:
    p = path.lower()
    if p.startswith("app/src/test/") or "golden" in p or p.endswith(".md"):
        return None
    if "res/values-" in p or "translate_strings.py" in p or "run-translations" in p:
        return "i18n"
    if p.startswith(BUILD_PATH_PREFIXES) or p.endswith(BUILD_PATH_SUFFIXES):
        return "build_ci"
    if any(tok in p for tok in ("volume", "music", "media", "audio", "lyrics")):
        return "volume_media"
    if any(tok in p for tok in ("timer", "clock", "stopwatch", "recording", "hotspot")):
        return "clocks_live"
    if any(tok in p for tok in ("idlewidget", "launcher", "utility", "pinned", "faceid", "faceunlock")):
        return "widgets_utils"
    if any(tok in p for tok in ("/ui/", "blur", "cutout", "pulsemorph", "edgepulse", "collapsedslot")):
        return "ui_layout"
    if any(tok in p for tok in ("notification", "overlay", "call", "service/", "otp")):
        return "notifications_calls"
    if "res/values" in p:
        return "i18n"
    return None


def _is_build_path(path: str) -> bool:
    p = path.lower()
    return p.startswith(BUILD_PATH_PREFIXES) or p.endswith(BUILD_PATH_SUFFIXES)


def _is_i18n_path(path: str) -> bool:
    p = path.lower()
    return "res/values-" in p or "translate_strings.py" in p or "run-translations" in p


def detect_area(
    subject: str,
    body: str,
    files: tuple[str, ...],
    scope: str | None,
    kind: str | None = None,
) -> str:
    kind_low = (kind or "").lower()
    scope_low = (scope or "").lower()

    if kind_low in {"i18n", "l10n"} or (files and all(_is_i18n_path(f) for f in files)):
        return "i18n"
    if kind_low in {"ci", "build", "docs"} or (files and all(_is_build_path(f) for f in files)):
        return "build_ci"
    if scope_low in SCOPE_AREA_MAP:
        return SCOPE_AREA_MAP[scope_low]

    subj_low = subject.lower()
    for area, pattern in SUBJECT_AREA_PATTERNS:
        if pattern.search(subj_low):
            return area

    # Fall back to majority vote over changed source files (ignoring tests/docs).
    votes = Counter(area for f in files if (area := _path_area(f)) is not None)
    if votes:
        return votes.most_common(1)[0][0]

    if "translate" in body.lower() or "libretranslate" in body.lower():
        return "i18n"
    return "notifications_calls"


def classify_category(kind: str | None, subject: str, files: tuple[str, ...]) -> str:
    kind_low = (kind or "").lower()
    subj_low = subject.lower()

    if kind_low in {"build", "ci", "chore", "docs", "style"}:
        return "build"
    if kind_low == "test" or (files and all("src/test/" in f.lower() or "golden" in f.lower() for f in files)):
        return "internal"
    if kind_low == "perf":
        return "perf"
    if kind_low == "fix":
        return "fix"
    if kind_low == "refactor" or re.search(r"\b(?:log tag|file scope|unused|cleanup|tidy|rename)\b", subj_low):
        return "internal"
    if kind_low in {"feat", "i18n", "l10n"}:
        return "highlight"
    if re.search(r"\b(?:optimi[sz]e|leak|watchdog|memory)\b", subj_low):
        return "perf"
    if re.search(r"\b(?:fix(?:e[ds])?|prevent|resolve[ds]?|repair|bug|swap)\b", subj_low):
        return "fix"
    if re.search(r"\b(?:add|added|implement|support|redesign|rework|improve|enhance|morph)\b", subj_low):
        return "highlight"
    if files and all(_is_build_path(f) for f in files):
        return "build"
    return "internal"


def filter_reverted_commits(commits: list[CommitInfo]) -> list[CommitInfo]:
    """Cancel pairs of commits and their reverts within the same release range.

    Expects commits ordered newest-to-oldest (default `git log` order), so a
    revert-of-a-revert cancels both reverts and preserves the original commit.
    """
    cancelled: set[str] = set()
    by_subject: dict[str, list[str]] = {}
    for commit in commits:
        by_subject.setdefault(commit.subject, []).append(commit.sha)

    def find_target_sha(commit: CommitInfo) -> str | None:
        sha_match = REVERT_SHA_RE.search(commit.body)
        if sha_match:
            prefix = sha_match.group(1).lower()
            for candidate in commits:
                if candidate.sha != commit.sha and candidate.sha.lower().startswith(prefix):
                    return candidate.sha
        subj_match = REVERT_SUBJECT_RE.match(commit.subject)
        if subj_match:
            target_subject = subj_match.group(1)
            for candidate_sha in by_subject.get(target_subject, ()):
                if candidate_sha != commit.sha:
                    return candidate_sha
        return None

    for commit in commits:
        if commit.sha in cancelled:
            continue
        target_sha = find_target_sha(commit)
        if target_sha is not None:
            cancelled.add(commit.sha)
            cancelled.add(target_sha)

    return [commit for commit in commits if commit.sha not in cancelled]


def _repo_owner(repo: str) -> str:
    return repo.split("/", 1)[0].lower() if "/" in repo else ""


def parse_commits(from_ref: str, to_ref: str, cwd: Path, repo: str = DEFAULT_REPO) -> list[CommitInfo]:
    """Read non-merge commits in range, attach PR metadata, and cancel in-range reverts."""
    rev_range = f"{from_ref}..{to_ref}" if from_ref != to_ref else to_ref
    raw_log = run_git(
        ["log", "--no-merges", "--format=%H%x1f%an%x1f%ae%x1f%s%x1f%b%x1e", rev_range],
        cwd,
        warn_on_error=True,
    )
    if not raw_log.strip():
        return []

    raw_files = run_git(["log", "--no-merges", "--name-only", "--format=COMMIT:%H", rev_range], cwd)
    files_by_sha: dict[str, list[str]] = {}
    current_sha = ""
    for line in raw_files.splitlines():
        if line.startswith("COMMIT:"):
            current_sha = line[len("COMMIT:") :].strip()
            files_by_sha.setdefault(current_sha, [])
        elif line.strip() and current_sha:
            files_by_sha[current_sha].append(line.strip())

    # Capture direct topic-branch PR associations chronologically so feature PRs
    # claim their commits before a downstream same-repo dev -> main merge runs.
    owner = _repo_owner(repo)
    merge_raw = run_git(["log", "--merges", "--reverse", "--format=%H%x1f%s", rev_range], cwd)
    pr_by_child_sha: dict[str, int] = {}
    for line in merge_raw.splitlines():
        if "\x1f" not in line:
            continue
        merge_sha, merge_subj = line.split("\x1f", 1)
        match = MERGE_PR_RE.match(merge_subj.strip())
        if not match:
            continue
        pr_num = int(match.group(1))
        pr_owner = match.group(2).lower()
        pr_branch = match.group(3).lower()
        if owner and pr_owner == owner and pr_branch in {"dev", "main"}:
            continue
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
        sha, author_name, author_email, subject = (p.strip() for p in parts[:4])
        body = parts[4].strip() if len(parts) > 4 else ""
        if NOISE_COMMIT_RE.match(subject):
            continue
        pr_num = pr_by_child_sha.get(sha)
        if pr_num is None:
            pr_match = PR_SUFFIX_RE.search(subject)
            if pr_match:
                pr_num = int(pr_match.group(1))
        co_authors = tuple((m.group(1).strip(), m.group(2).strip()) for m in CO_AUTHOR_RE.finditer(body))
        files = tuple(files_by_sha.get(sha, ()))
        kind, scope, clean_subject = parse_conventional(subject)
        area = detect_area(subject, body, files, scope, kind=kind)
        category = classify_category(kind, subject, files)
        commits.append(
            CommitInfo(
                sha=sha,
                author_name=author_name,
                author_email=author_email,
                subject=subject,
                body=body,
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
    return filter_reverted_commits(commits)


def extract_merge_pr_numbers(from_ref: str, to_ref: str, cwd: Path) -> list[int]:
    rev_range = f"{from_ref}..{to_ref}" if from_ref != to_ref else to_ref
    nums: list[int] = []
    for line in run_git(["log", "--merges", "--format=%s", rev_range], cwd).splitlines():
        match = MERGE_PR_RE.match(line.strip())
        if match:
            nums.append(int(match.group(1)))
    return nums


def github_get_json(path: str, token: str | None) -> dict | list | None:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "SmartIsland-ReleaseNotes-Generator",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(f"https://api.github.com{path}", headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except (urllib.error.URLError, TimeoutError, ValueError):
        return None


def login_from_email(email: str) -> str | None:
    match = NOREPLY_RE.match(email.strip())
    return match.group(1) if match else None


def resolve_identities_and_prs(
    commits: list[CommitInfo],
    merge_pr_numbers: list[int],
    repo: str,
    token: str | None,
    use_api: bool = True,
    from_ref: str = "",
    to_ref: str = "",
) -> tuple[dict[str, AuthorIdentity], list[PullRequestInfo]]:
    identities: dict[str, AuthorIdentity] = {}
    name_to_login: dict[str, str] = {}
    sha_to_login: dict[str, str] = {}

    # Batch-resolve author logins via the compare endpoint (1 API call instead of N).
    if use_api and repo and from_ref and to_ref and from_ref != to_ref:
        base = urllib.parse.quote(from_ref, safe="")
        head = urllib.parse.quote(to_ref, safe="")
        compare = github_get_json(f"/repos/{repo}/compare/{base}...{head}", token)
        if isinstance(compare, dict):
            for entry in compare.get("commits") or []:
                if not isinstance(entry, dict):
                    continue
                sha = entry.get("sha")
                gh_author = entry.get("author")
                if sha and isinstance(gh_author, dict) and gh_author.get("login"):
                    sha_to_login[sha] = gh_author["login"]

    def register_author(name: str, email: str, sha: str | None) -> AuthorIdentity:
        key = email.lower() or name.lower()
        existing = identities.get(key)
        if existing is not None:
            return existing
        login = login_from_email(email) or (sha_to_login.get(sha) if sha else None)
        if not login and use_api and sha and repo and not sha_to_login:
            data = github_get_json(f"/repos/{repo}/commits/{sha}", token)
            if isinstance(data, dict) and isinstance(data.get("author"), dict):
                login = data["author"].get("login")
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
            for ident in identities.values():
                if not ident.login and ident.name.lower() == login.lower():
                    ident.login = login

    for ident in identities.values():
        if not ident.login and ident.name.lower() in name_to_login:
            ident.login = name_to_login[ident.name.lower()]

    return identities, prs


def format_contributors_line(handles: list[str], label: str = "Contributor") -> str:
    unique = list(dict.fromkeys(h for h in handles if h))
    if not unique:
        return ""
    base = label[:-1] if label.endswith("s") and len(label) > 1 else label
    title = f"{base}s" if len(unique) > 1 else base
    return f"**{title}:** {' '.join(unique)}"


def identity_display(name: str, email: str, identities: dict[str, AuthorIdentity]) -> str:
    ident = identities.get(email.lower() or name.lower())
    return ident.display if ident else name


def parse_changelog_section(changelog_path: Path, version: str) -> list[str]:
    """Read top-level bullet lines under `## [<version>]` from CHANGELOG.md."""
    if not changelog_path.is_file():
        return []
    text = changelog_path.read_text(encoding="utf-8", errors="replace")
    header_re = re.compile(rf"^##\s+\[?{re.escape(version)}\]?(?:\s+-.*)?$")
    capture = False
    bullets: list[str] = []
    for line in text.splitlines():
        if line.startswith("## "):
            if capture:
                break
            if header_re.match(line.strip()):
                capture = True
            continue
        if capture and line.startswith(("- ", "* ")):
            item = line[2:].strip()
            if item and not NOISE_BULLET_RE.match(item):
                bullets.append(item.rstrip("."))
    return bullets


def _bullet_limit(commit: CommitInfo, default: int) -> int:
    issue_lines = sum(1 for line in commit.body.splitlines() if ISSUE_LINE_RE.match(line.strip()))
    return max(default, issue_lines) if issue_lines else default


def _append_commit_item(lines: list[str], commit: CommitInfo, default_limit: int) -> None:
    lines.append(f"- {ensure_period(commit.clean_subject)}")
    for sub in extract_body_bullets(commit.body, limit=_bullet_limit(commit, default_limit)):
        lines.append(f"  - {ensure_period(sub)}")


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

    lines: list[str] = [
        f"# Smart Island {version_tag}",
        "",
        f"**Smart Island {version_tag}** delivers a lightweight, privacy-conscious Dynamic Island experience "
        "for Android with glanceable notifications, playback controls, timers, calls, system events, and quick utilities.",
    ]
    if changelog_bullets:
        lines.extend(["", "Key highlights in this release:"])
        for bullet in changelog_bullets:
            lines.append(f"- {ensure_period(bullet)}")
    lines.extend(["", "---"])

    # Highlights
    rendered_highlights: list[str] = []
    for area_key, heading, lead in HIGHLIGHT_AREAS:
        area_commits = highlight_commits.get(area_key, [])
        if not area_commits:
            continue
        sec: list[str] = [heading, "", lead, ""]
        contributors: list[str] = []
        for commit in area_commits:
            _append_commit_item(sec, commit, default_limit=4)
            contributors.append(identity_display(commit.author_name, commit.author_email, identities))
            for co_name, co_email in commit.co_authors:
                contributors.append(identity_display(co_name, co_email, identities))
        contrib_line = format_contributors_line(contributors)
        if contrib_line:
            sec.extend(["", contrib_line])
        sec.extend(["", "---"])
        rendered_highlights.append("\n".join(sec))

    if rendered_highlights:
        lines.extend(["", "## ✨ Highlights", "", "\n\n".join(rendered_highlights)])

    # Performance
    if perf_commits:
        lines.extend(["", "## ⚡ Performance & Optimizations", ""])
        for commit in perf_commits:
            _append_commit_item(lines, commit, default_limit=3)
        lines.extend(["", "---"])

    # Bug fixes
    if fix_commits:
        lines.extend(["", "## 🛠️ Stability & Bug Fixes", ""])
        for area_key, _, _ in HIGHLIGHT_AREAS:
            area_fixes = fix_commits.get(area_key, [])
            if not area_fixes:
                continue
            lines.extend([f"### {SUBSYSTEM_LABELS.get(area_key, 'General')}", ""])
            for commit in area_fixes:
                _append_commit_item(lines, commit, default_limit=6)
            lines.append("")
        lines.append("---")

    # Internal improvements
    if internal_commits:
        lines.extend(["", "## ♻️ Internal Improvements", ""])
        for commit in internal_commits:
            lines.append(f"- {ensure_period(commit.clean_subject)}")
        lines.extend(["", "---"])

    # Pull Request Highlights
    if prs:
        lines.extend(["", "## 🔀 Pull Request Highlights", ""])
        prs_by_author: dict[str, list[PullRequestInfo]] = {}
        for pr in prs:
            prs_by_author.setdefault(pr.author_login, []).append(pr)
        for login, user_prs in prs_by_author.items():
            lines.append(f"- **@{login}:**")
            for pr in user_prs:
                lines.append(f"  - {ensure_period(format_sentence(pr.title) + f' (#{pr.number})')}")
        lines.extend(["", "---"])

    # Build & Tooling
    if build_commits:
        lines.extend(["", "## 🧱 Build & Tooling", ""])
        build_contribs: list[str] = []
        for commit in build_commits:
            lines.append(f"- {ensure_period(commit.clean_subject)}")
            build_contribs.append(identity_display(commit.author_name, commit.author_email, identities))
        contrib_line = format_contributors_line(build_contribs)
        if contrib_line:
            lines.extend(["", contrib_line])
        lines.extend(["", "---"])

    # Contributors
    contrib_areas: dict[str, set[str]] = {}
    contrib_prs: dict[str, set[int]] = {}
    for commit in commits:
        handles = [identity_display(commit.author_name, commit.author_email, identities)]
        handles.extend(identity_display(co_name, co_email, identities) for co_name, co_email in commit.co_authors)
        for handle in handles:
            contrib_areas.setdefault(handle, set()).add(SUBSYSTEM_LABELS.get(commit.area, "Core"))
            if commit.pr_number is not None:
                contrib_prs.setdefault(handle, set()).add(commit.pr_number)
    for pr in prs:
        handle = f"@{pr.author_login}"
        contrib_areas.setdefault(handle, set())
        contrib_prs.setdefault(handle, set()).add(pr.number)

    all_handles = list(contrib_areas.keys())
    if all_handles:
        lines.extend(["", "## ❤️ Contributors", "", f"Thank you to everyone who contributed to Smart Island {version_tag}:", ""])
        for handle in all_handles:
            areas_str = ", ".join(sorted(contrib_areas[handle])) if contrib_areas[handle] else "Pull request contributions"
            pr_list = sorted(contrib_prs.get(handle, ()))
            pr_suffix = f" ({', '.join(f'#{n}' for n in pr_list)})" if pr_list else ""
            lines.append(f"- **{handle}** — {areas_str}{pr_suffix}")
        lines.extend(["", " · ".join(all_handles), "", "---"])

    # Download & Install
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
    parser = argparse.ArgumentParser(description="Generate categorized GitHub release notes.")
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY", DEFAULT_REPO))
    parser.add_argument("--version", required=True, help="Release version (e.g. 7.9.3 or v7.9.3)")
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

    commits = parse_commits(from_ref, args.to_ref, cwd, repo=args.repo)
    merge_pr_numbers = extract_merge_pr_numbers(from_ref, args.to_ref, cwd)
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    identities, prs = resolve_identities_and_prs(
        commits=commits,
        merge_pr_numbers=merge_pr_numbers,
        repo=args.repo,
        token=token,
        use_api=not args.no_api,
        from_ref=from_ref,
        to_ref=args.to_ref,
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
