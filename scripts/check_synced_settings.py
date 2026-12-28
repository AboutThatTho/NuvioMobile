#!/usr/bin/env python3
"""Stops a new setting that would stay on one device: every setting syncs and is backed up (CLAUDE.md, "Hard rules").

A setting listed in SharingCatalog (or MediaSharing, for Music) goes to the user's other devices, the sync server, the
backup file and the Google Drive backup. This finds the saved values that are not listed:
  - a DataStore key, stringPreferencesKey("name") and the like, whose name is not in the catalogue;
  - a SharedPreferences file, getSharedPreferences("name", ...), which the catalogue can't see at all.

Those there already are the baseline (scripts/synced_settings_baseline.txt). A new one fails the check. Then either
  - list it: SharingCatalog.kt + SharingStrings.kt, and for a Live TV setting its group in SyncParts.kt; or
  - when it is no setting (a cache, a sign-in, something only this device can use), say so on its line:
    "// sync-check: ok: <why>".

  scripts/check_synced_settings.py            check (CI)
  scripts/check_synced_settings.py --update   rewrite the baseline, after listing or removing old ones
"""
import re
import sys

from check_hardcoded import ROOT, sources

BASELINE = ROOT / "scripts/synced_settings_baseline.txt"
SHARING = "app/src/main/java/com/nuvio/tv/settings/sharing/"
LISTED = re.compile(r'\b(?:SharingField\(\s*"[^"]*"|field\(\s*MUSIC)\s*,\s*"([^"]+)"')
SAVED = re.compile(r'\b(?:\w+PreferencesKey|getSharedPreferences)\s*\(\s*([^,)\s]+)')
OK = "sync-check: ok:"


def listed():
    text = "".join((ROOT / SHARING / f).read_text(encoding="utf-8") for f in ("SharingCatalog.kt", "MediaSharing.kt"))
    return set(LISTED.findall(text))


def unlisted(text, known):
    """The saved values in one file's text that no catalogue entry covers."""
    lines = text.splitlines()
    found = set()
    for m in SAVED.finditer(text):
        name = m[1]
        # The name can stand on the line after the bracket: the remark may be on either.
        around = lines[text.count("\n", 0, m.start()):text.count("\n", 0, m.end()) + 1]
        if name.strip('"') not in known and not any(OK in line for line in around):
            found.add(name)
    return found


def current():
    known = listed()
    files = (f for f in sources() if not f.startswith(SHARING))
    return {(f, name) for f in files for name in unlisted((ROOT / f).read_text(encoding="utf-8", errors="replace"), known)}


def read_baseline():
    rows = BASELINE.read_text(encoding="utf-8").splitlines() if BASELINE.exists() else []
    return {tuple(r.split(" ", 1)) for r in rows if r.strip() and not r.startswith("#")}


if __name__ == "__main__":
    now = current()
    if "--update" in sys.argv:
        BASELINE.write_text("# Saved values that are not in SharingCatalog, when last recorded (scripts/check_synced_settings.py).\n"
                            "# Some are caches and sign-ins, some are older settings still to be listed. Don't add new ones.\n"
                            + "".join(f"{f} {name}\n" for f, name in sorted(now)), encoding="utf-8", newline="\n")
        print(f"Wrote {BASELINE.relative_to(ROOT).as_posix()}: {len(now)}.")
        sys.exit(0)
    new = sorted(now - read_baseline())
    if new:
        print("New saved values that neither sync nor get backed up (CLAUDE.md, \"Hard rules\"):")
        print("\n".join(f"  {f}: {name}" for f, name in new))
        print("A setting: list it in SharingCatalog.kt and SharingStrings.kt (Live TV: also in SyncParts.kt).\n"
              "Not a setting: end its line with \"// sync-check: ok: <why>\".")
        sys.exit(1)
    print("Synced settings: OK.")
