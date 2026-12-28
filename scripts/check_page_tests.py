#!/usr/bin/env python3
"""Every page test runs in CI: fails when a test that checks a page's layout is in no group of .github/workflows/ui-checks.yml.

    python scripts/check_page_tests.py
"""
import fnmatch
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TESTS = ROOT / "app/src/test/java"
WORKFLOW = ROOT / ".github/workflows/ui-checks.yml"
LAYOUT = re.compile(r"\b(assertNothingCutOff|assertTapsFit|ThemePicturesTest)\b")


def groups(workflow: str) -> list[str]:
    return [t for line in re.findall(r"^\s*tests: (.+)$", workflow, re.M) for t in line.split() if t.startswith("com.")]


def left_out(classes: list[str], patterns: list[str]) -> list[str]:
    return [c for c in classes if not any(fnmatch.fnmatchcase(c, p) for p in patterns)]


def page_tests() -> list[str]:
    found = []
    for file in sorted(TESTS.rglob("*Test.kt")):
        text = file.read_text(encoding="utf-8")
        if LAYOUT.search(text):
            package = re.search(r"^package (\S+)", text, re.M).group(1)
            found.append(f"{package}.{file.stem}")
    return found


def main() -> int:
    missing = left_out(page_tests(), groups(WORKFLOW.read_text(encoding="utf-8")))
    if missing:
        print("These page tests are in no group of .github/workflows/ui-checks.yml, so CI doesn't run them:")
        print("\n".join(f"  {m}" for m in missing))
        return 1
    print("Every page test runs in CI.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
