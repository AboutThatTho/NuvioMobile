#!/usr/bin/env python3
"""The lists of old exceptions (scripts/*_baseline.txt) may only shrink.

Compares them with the commit the change goes into, and fails when a count went up or a line was added. A file that moved
keeps its counts: a new path is fine when the old one with the same name is gone.

    python scripts/check_baselines.py <commit or branch>
"""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LISTS = ["file_size_baseline.txt", "hardcoded_baseline.txt", "shared_parts_baseline.txt", "synced_settings_baseline.txt", "page_tests_baseline.txt"]


def parse(text: str) -> dict[str, list[int]]:
    """Each line's name with its counts; a line without counts counts as one."""
    found = {}
    for line in text.splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        words = line.split()
        numbers = []
        while words and words[0].isdigit():
            numbers.append(int(words.pop(0)))
        found[" ".join(words)] = numbers or [1]
    return found


def grown(before: dict[str, list[int]], now: dict[str, list[int]]) -> list[str]:
    gone = {}
    for name in before.keys() - now.keys():
        gone.setdefault(name.split("/")[-1], []).append(before[name])
    problems = []
    for name, counts in now.items():
        moved = gone.get(name.split("/")[-1])
        old = before.get(name) or (moved.pop() if moved else [0] * len(counts))
        old = old + [0] * (len(counts) - len(old))
        if any(n > o for n, o in zip(counts, old)):
            problems.append(f"{name}: {old} -> {counts}")
    return problems


def main(against: str) -> int:
    failed = False
    for name in LISTS:
        file = ROOT / "scripts" / name
        old = subprocess.run(["git", "show", f"{against}:scripts/{name}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
        if old.returncode or not file.exists():
            continue  # A list that is new, or gone
        problems = grown(parse(old.stdout), parse(file.read_text(encoding="utf-8")))
        if problems:
            failed = True
            print(f"scripts/{name} grew. Fix the code instead of recording more:")
            print("\n".join(f"  {p}" for p in problems))
    if not failed:
        print("No list of exceptions grew.")
    return 1 if failed else 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1]))
