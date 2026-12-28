#!/usr/bin/env python3
"""Every page has a layout test, and every one of those tests runs in CI.

Fails when a test that checks a page's layout is in no group of .github/workflows/ui-checks.yml, and when a page of
ui/navigation/Screen.kt has no such test. Pages without one today are in scripts/page_tests_baseline.txt, which may only shrink.

    python scripts/check_page_tests.py [--update]
"""
import fnmatch
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TESTS = [ROOT / "app/src/test/java", ROOT / "music-tv/test"]
WORKFLOW = ROOT / ".github/workflows/ui-checks.yml"
NAV = ROOT / "app/src/main/java/com/nuvio/tv/ui/navigation"
BASELINE = ROOT / "scripts/page_tests_baseline.txt"
LAYOUT = re.compile(r"\b(assertNothingCutOff|assertTapsFit|assertSameStart|assertRemoteReachesAll|assertLooksAsSaved|ThemePicturesTest|EveryScreen|MenuPage)\b")

# Pages whose tests draw the inside of the page, without its view model: what they call there.
INSIDE = {
    "Home": ["ModernHomeContent"], "Discover": ["DiscoverScreen"], "Music": ["MusicHomeScreen"], "Settings": ["SettingsScreenHarness"],
    "Calendar": ["MuiCalendarChrome"], "OnDemand": ["MuiTidyBody"], "DiscoverMix": ["DiscoverMixScreen"],
}


def groups(workflow: str) -> list[str]:
    return [t for line in re.findall(r"^\s*tests: (.+)$", workflow, re.M) for t in line.split() if t.startswith("com.")]


def left_out(classes: list[str], patterns: list[str]) -> list[str]:
    return [c for c in classes if not any(fnmatch.fnmatchcase(c, p) for p in patterns)]


def layout_tests() -> dict[Path, str]:
    files = (f for folder in TESTS for f in sorted(folder.rglob("*Test.kt")))
    return {f: text for f in files if LAYOUT.search(text := f.read_text(encoding="utf-8"))}


def page_tests() -> list[str]:
    """Every test class in those files: one file can hold several."""
    found = []
    for file, text in layout_tests().items():
        package = re.search(r"^package (\S+)", text, re.M).group(1)
        found += [f"{package}.{name}" for name in re.findall(r"^(?:open |internal )*class (\w+Test)\b", text, re.M)]
    return found


def routes(screens: str) -> list[str]:
    return re.findall(r"^    data object (\w+) : Screen\(", screens, re.M)


def pages(nav: str) -> dict[str, set[str]]:
    """The composables each route draws: what is called between its `composable(...)` and the next one."""
    found = {}
    for part in re.split(r"\b\w*[cC]omposable\(", nav)[1:]:
        route = re.match(r"\s*(?:route = )?Screen\.(\w+)\.route", part)
        if route:
            found.setdefault(route.group(1), set()).update(re.findall(r"\b([A-Z]\w*(?:Screen|Route|Page|Host|Content))\(", part))
    return found


def untested(names: list[str], drawn: dict[str, set[str]], tests: str) -> list[str]:
    return [r for r in names if not any(re.search(rf"\b{p}\(", tests) for p in [*drawn.get(r, ()), *INSIDE.get(r, ())])]


def main(update: bool = False) -> int:
    failed = False
    missing = left_out(page_tests(), groups(WORKFLOW.read_text(encoding="utf-8")))
    if missing:
        print("These page tests are in no group of .github/workflows/ui-checks.yml, so CI doesn't run them:")
        print("\n".join(f"  {m}" for m in missing))
        failed = True
    nav = "\n".join(f.read_text(encoding="utf-8") for f in sorted(NAV.glob("*.kt")))
    bare = untested(routes((NAV / "Screen.kt").read_text(encoding="utf-8")), pages(nav), "\n".join(layout_tests().values()))
    known = {l.strip() for l in BASELINE.read_text(encoding="utf-8").splitlines() if l and not l.startswith("#")} if BASELINE.exists() else set()
    if update:
        kept = [r for r in bare if r in known or not BASELINE.exists()]
        BASELINE.write_text(
            "# Pages of ui/navigation/Screen.kt that no layout test draws whole (scripts/check_page_tests.py).\n"
            "# Take a page out when it has a test. Never add one: write its test, with EveryScreen if you can.\n" + "".join(f"{r}\n" for r in kept),
            encoding="utf-8", newline="\n")
        known = set(kept)
    new = [r for r in bare if r not in known]
    if new:
        print("These pages of Screen.kt have no layout test (docs/THEME.md, \"Checks on five screens\"): " + ", ".join(new))
        failed = True
    done = sorted(known - set(bare))
    if done:
        print("These have a test now; take them out of scripts/page_tests_baseline.txt (--update): " + ", ".join(done))
        failed = True
    if not failed:
        print(f"Every page test runs in CI. Pages still without one: {len(bare)}.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main("--update" in sys.argv[1:]))
