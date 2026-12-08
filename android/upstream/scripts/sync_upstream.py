#!/usr/bin/env python3
"""Sync helper and zero-intrusion verifier against starriv/vicu upstream.

Pure Python 3 stdlib implementation (no third-party YAML package required):
1. Optionally fetches upstream remote (`git fetch upstream`).
2. Verifies zero intrusion outside `android/` and `.github/workflows/android*.yml`.
3. Classifies commits/files between `SYNC_STATE.json`'s `upstream_sha` and target ref
   using `android/upstream/MODULE_MAP.yaml`.
4. Invokes `export_strings.py` when `Localizable.xcstrings` changed or `--export-strings` is passed.
"""

from __future__ import annotations

import argparse
import datetime
import json
import re
import subprocess
import sys
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, List, Optional, Tuple

VALID_TIERS = (
    "P0_PROTOCOL_CORE",
    "P1_FEATURE_UI",
    "P2_AUTO_L10N",
    "IGNORE_IOS_ONLY",
)


@dataclass
class ModuleRule:
    pattern: str
    tier: str
    target_module: str
    notes: str


def parse_module_map(yaml_path: Path) -> List[ModuleRule]:
    """Parse the structured `rules:` list from MODULE_MAP.yaml using stdlib only."""
    rules: List[ModuleRule] = []
    current: Optional[Dict[str, str]] = None
    in_rules = False

    def flush_current() -> None:
        if current is None:
            return
        for required in ("pattern", "tier", "target_module"):
            if required not in current:
                raise ValueError(f"Malformed rule in {yaml_path}: missing '{required}' in {current}")
        tier = current["tier"]
        if tier not in VALID_TIERS:
            raise ValueError(f"Invalid tier '{tier}' in {yaml_path}; expected one of {VALID_TIERS}")
        rules.append(
            ModuleRule(
                pattern=current["pattern"],
                tier=tier,
                target_module=current["target_module"],
                notes=current.get("notes", ""),
            )
        )

    for line_no, raw_line in enumerate(yaml_path.read_text(encoding="utf-8").splitlines(), start=1):
        stripped = raw_line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        if stripped == "rules:":
            in_rules = True
            continue
        if not in_rules:
            continue

        if stripped.startswith("- "):
            flush_current()
            current = {}
            rest = stripped[2:].strip()
            if rest and ":" in rest:
                k, v = rest.split(":", 1)
                current[k.strip()] = unquote_yaml_scalar(v)
        elif current is not None and ":" in stripped:
            k, v = stripped.split(":", 1)
            current[k.strip()] = unquote_yaml_scalar(v)
        else:
            raise ValueError(f"Unexpected YAML syntax at {yaml_path}:{line_no}: {raw_line}")

    flush_current()
    if not rules:
        raise ValueError(f"No rules parsed from {yaml_path}")
    return rules


def unquote_yaml_scalar(raw: str) -> str:
    val = raw.strip()
    if len(val) >= 2 and ((val[0] == '"' and val[-1] == '"') or (val[0] == "'" and val[-1] == "'")):
        return val[1:-1]
    return val


def glob_to_regex(pattern: str) -> re.Pattern:
    """Convert POSIX path glob supporting `**`, `*`, `?` to an anchored regex."""
    i = 0
    n = len(pattern)
    parts: List[str] = ["^"]
    while i < n:
        if pattern[i : i + 3] == "**/":
            parts.append("(?:.*/)?")
            i += 3
        elif pattern[i : i + 2] == "**":
            parts.append(".*")
            i += 2
        elif pattern[i] == "*":
            parts.append("[^/]*")
            i += 1
        elif pattern[i] == "?":
            parts.append("[^/]")
            i += 1
        else:
            parts.append(re.escape(pattern[i]))
            i += 1
    parts.append("$")
    return re.compile("".join(parts))


def classify_file(path: str, compiled_rules: List[Tuple[re.Pattern, ModuleRule]]) -> Optional[ModuleRule]:
    for regex, rule in compiled_rules:
        if regex.match(path):
            return rule
    return None


def run_git(repo_root: Path, args: List[str], check: bool = True) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["git", *args],
        cwd=str(repo_root),
        text=True,
        capture_output=True,
        check=check,
    )


def main(argv: Optional[List[str]] = None) -> int:
    repo_root = Path(__file__).resolve().parents[3]
    sync_state_path = repo_root / "android" / "upstream" / "SYNC_STATE.json"
    module_map_path = repo_root / "android" / "upstream" / "MODULE_MAP.yaml"
    export_script_path = repo_root / "android" / "upstream" / "scripts" / "export_strings.py"

    parser = argparse.ArgumentParser(description="Analyze and sync starriv/vicu upstream into android/")
    parser.add_argument("--dry-run", action="store_true", help="Do not mutate SYNC_STATE.json or strings.xml")
    parser.add_argument("--no-fetch", action="store_true", help="Skip git fetch upstream")
    parser.add_argument("--target-ref", default="upstream/main", help="Upstream ref to compare against")
    parser.add_argument("--base-sha", default=None, help="Override base SHA from SYNC_STATE.json")
    parser.add_argument(
        "--export-strings",
        action="store_true",
        help="Invoke export_strings.py even if Resources/Localizable.xcstrings was not in diff range",
    )
    parser.add_argument(
        "--update-state",
        action="store_true",
        help="Update SYNC_STATE.json to target ref SHA (ignored when --dry-run is active)",
    )
    args = parser.parse_args(argv)

    sync_state = json.loads(sync_state_path.read_text(encoding="utf-8"))
    rules = parse_module_map(module_map_path)
    compiled_rules = [(glob_to_regex(r.pattern), r) for r in rules]

    if not args.no_fetch:
        fetch_res = run_git(repo_root, ["fetch", "upstream"], check=False)
        if fetch_res.returncode != 0:
            print(f"ERROR: git fetch upstream failed:\n{fetch_res.stderr}", file=sys.stderr)
            return 1

    # 1. Zero-intrusion verification against upstream ref
    intrusion = run_git(
        repo_root,
        ["diff", "--name-status", args.target_ref, "--", ":!android", ":!.github/workflows/android*.yml"],
        check=True,
    )
    if intrusion.stdout.strip():
        print("FAIL: Zero-intrusion check failed! Non-Android paths differ from upstream:", file=sys.stderr)
        print(intrusion.stdout.strip(), file=sys.stderr)
        return 2

    base_sha = args.base_sha or sync_state["upstream_sha"]
    target_sha = run_git(repo_root, ["rev-parse", args.target_ref]).stdout.strip()
    target_short = run_git(repo_root, ["rev-parse", "--short", target_sha]).stdout.strip()
    target_date = run_git(repo_root, ["show", "-s", "--format=%cI", target_sha]).stdout.strip()

    commits_out = run_git(repo_root, ["log", "--oneline", f"{base_sha}..{target_sha}"]).stdout.strip()
    commit_lines = commits_out.splitlines() if commits_out else []

    diff_out = run_git(repo_root, ["diff", "--name-status", f"{base_sha}..{target_sha}"]).stdout.strip()
    diff_entries: List[Tuple[str, str]] = []
    for line in diff_out.splitlines():
        if not line.strip():
            continue
        parts = line.split("\t")
        status = parts[0]
        file_path = parts[-1]
        diff_entries.append((status, file_path))

    grouped: Dict[str, List[Tuple[str, str, str]]] = defaultdict(list)
    unmapped: List[Tuple[str, str]] = []
    xcstrings_changed = False

    for status, file_path in diff_entries:
        if file_path == "Resources/Localizable.xcstrings":
            xcstrings_changed = True
        rule = classify_file(file_path, compiled_rules)
        if rule is None:
            unmapped.append((status, file_path))
        else:
            grouped[rule.tier].append((status, file_path, rule.target_module))

    mode_tag = "DRY-RUN" if args.dry_run else "APPLY"
    print(f"=== Vicu Android Upstream Sync ({mode_tag}) ===")
    print(f"Anchor SHA : {base_sha[:12]} -> Target ({args.target_ref}): {target_short} ({target_sha})")
    print(f"Zero-Intrusion Check (`git diff {args.target_ref} -- ':!android' ':!.github/workflows/android*.yml'`): PASS (empty)")
    print(f"Upstream Commits Pending: {len(commit_lines)} | Changed Files: {len(diff_entries)}")
    print(f"Loaded Rules from MODULE_MAP.yaml: {len(rules)}")

    if commit_lines:
        print("\nCommits:")
        for line in commit_lines[:20]:
            print(f"  {line}")
        if len(commit_lines) > 20:
            print(f"  ... ({len(commit_lines) - 20} more)")

    print("\nTier Classification Summary:")
    for tier in VALID_TIERS:
        items = grouped.get(tier, [])
        print(f"  - {tier:18s}: {len(items)} file(s)")
        for status, path, target_mod in items[:15]:
            print(f"      [{status}] {path} -> {target_mod}")
        if len(items) > 15:
            print(f"      ... ({len(items) - 15} more)")
    print(f"  - {'UNMAPPED':18s}: {len(unmapped)} file(s)")
    for status, path in unmapped:
        print(f"      [{status}] {path} -> (add rule to MODULE_MAP.yaml)")

    if xcstrings_changed or args.export_strings:
        print("\nRunning export_strings.py:")
        cmd = [sys.executable, str(export_script_path)]
        if args.dry_run:
            cmd.append("--dry-run")
        proc = subprocess.run(cmd, cwd=str(repo_root), text=True, capture_output=True)
        print(proc.stdout.rstrip())
        if proc.returncode != 0:
            print(proc.stderr.rstrip(), file=sys.stderr)
            return proc.returncode
    else:
        print("\nLocalization: Resources/Localizable.xcstrings unchanged in range (pass --export-strings to run).")

    if args.update_state and not args.dry_run:
        sync_state["upstream_sha"] = target_sha
        sync_state["upstream_short_sha"] = target_short
        sync_state["upstream_commit_date"] = target_date
        sync_state["last_synced_at"] = datetime.date.today().isoformat()
        sync_state_path.write_text(json.dumps(sync_state, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        print(f"\nUpdated {sync_state_path} -> {target_short}")

    return 0


if __name__ == "__main__":
    sys.exit(main())
