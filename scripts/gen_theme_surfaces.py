#!/usr/bin/env python3
"""Writes docs/THEME_SURFACES.md: every place the app draws a panel, menu, button edge or highlight the theme owns.

    python3 scripts/gen_theme_surfaces.py           # write it
    python3 scripts/gen_theme_surfaces.py --check    # CI: fail if it is stale, or a new pop-up skips the theme

A theme (docs/THEMES.md) changes all of these at once. The check is what keeps the list whole: a file that opens
its own window (Dialog or Popup) without a themed piece has to be themed, or named in ON_PURPOSE with the reason.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCES = [ROOT / "app/src/main/java/com/nuvio/tv", ROOT / "app/src/full/java/com/nuvio/tv",
           ROOT / "music-tv/kotlin/com/nuvio/tv"]
OUT = ROOT / "docs/THEME_SURFACES.md"

# The pieces that read the theme (ui/components/SkinSurfaces.kt and what is built on them): name -> what it draws.
PIECES = [
    ("Panels", "The body of a dialog, menu, drawer or side panel (`skinPanel`, and the Live TV panels built on it)",
     r"\bskinPanel\(|(?<!fun Modifier)\.(?:multiviewPanel|muiPickerPanel|overlayPanel|glass)\("),
    ("Dialogs and menus", "`NuvioDialog`, `NuvioMenuDialog`, `LiveDialog`, `SportsDialog` and the redesign's `MuiMenu` family",
     r"(?<!fun )\b(?:NuvioDialog|NuvioMenuDialog|LiveDialog|SportsDialog|MuiMenu|MuiDialogFrame|MuiSidePanel|MuiNameDialog)\("),
    ("Menu rows", "`NuvioMenuRow`", r"(?<!fun )\bNuvioMenuRow\("),
    ("Tabs", "`NuvioTab`, `NuvioTabSurface`", r"(?<!fun )\bNuvioTab(?:Surface)?\("),
    ("Highlight", "Fill and edge of a highlighted button, row or tile (`skinFocusFill`, `skinControlRing`)",
     r"\bskin(?:FocusFill|ControlRing)\("),
    ("Cards", "A card or tile in a page, with the theme's light edge (`skinCard`, `muiCard`)", r"(?<!fun Modifier)\.(?:skinCard|muiCard)\("),
    ("Control edges", "Light edge of a small control at rest (`skinControlBorder`)", r"\bskinControlBorder\("),
    ("Side menu", "Highlighted entry (`skinNavFill`, `skinNavContent`)", r"\bskinNav(?:Fill|Content)\("),
    ("Settings rows", "Rows, rail and chips of the settings screens", r"(?<!fun )\b(?:settingsRowColors|settingsRowsAreSoft|settingsFocusFillColor)\("),
    ("Page paint", "What a whole page is painted with (`NuvioTheme.colors.Page`, `muiScreenBackground`)",
     r"\bcolors\.Page\b|\bmuiScreenBackground\("),
    ("Read directly", "Other values of the theme (`NuvioTheme.skin`)", r"\bNuvioTheme\.skin\b"),
]

# Windows that draw their own look whatever the theme, and why. Nothing else may.
ON_PURPOSE = {
    "cameras/CameraView.kt": "A full-screen video.",
    "livetv/ui/RemoteButtonTester.kt": "A full black page to read key codes on.",
    "mobile/MobileTouchDialog.kt": "Only adds touch to a dialog; the screens that use it draw the themed body.",
    "music/MusicScreen.kt": "Whole pages of Music (Now Playing, Party, a video), painted like the page itself.",
    "ui/components/Synopsis.kt": "A full page of text over the title's own artwork.",
    "ui/screens/detail/EpisodeOptionsOverlay.kt": "A full page over the episode's own artwork (docs/THEME.md); its buttons follow the theme.",
    "ui/screens/detail/SharedTrailerOverlay.kt": "A full-screen video.",
    "ui/screens/profile/ProfileSelectionPin.kt": "A full page in the profile's own colours.",
    "ui/screens/settings/SettingsLockGate.kt": "The PIN page, full screen.",
    "youtube/ShortsPlayer.kt": "A full-screen video.",
}

# A rounded surface filled with a card colour by hand has no edge in Glass: it has to be a skinCard. Tiny tags (corners
# up to 8 dp), surfaces with a border of their own and gradients are left alone.
CARD_FILL = re.compile(r"\.?clip\((?P<shape>(?:[^()]|\([^()]*\))*)\)\s*\.background\((?!Brush)(?P<fill>(?:[^()]|\((?:[^()]|\([^()]*\))*\))*)\)(?!\s*\.border\()")
CARD_COLOUR = re.compile(r"\b(?:Mui\.(?:Card|Raised|Sheer|Panel)|BackgroundCard|BackgroundElevated|SurfaceVariant|SportsLook\.Card(?:Raised)?|ModernLook\.Card(?:Raised)?)\b")
SMALL = re.compile(r"RoundedCornerShape\([1-8]\.dp\)")
# Many small cells on one glass panel: an edge on each would be busy, and drawn for every cell while scrolling.
PLAIN_CARDS = {"livetv/mui/MuiGuide.kt"}


def plain_cards(rel, text):
    if rel in PLAIN_CARDS:
        return []
    return [text.count("\n", 0, m.start()) + 1 for m in CARD_FILL.finditer(text)
            if CARD_COLOUR.search(m["fill"]) and not SMALL.search(m["shape"])]


WINDOW = re.compile(r"^(?!\s*(?:fun|import|\*|//))(?:.*[\s.(])?(?:MobileTouchDialog|Dialog|Popup)\(\s*(?:$|onDismissRequest|popupPositionProvider|alignment)", re.M)


def sources():
    for base in SOURCES:
        for path in sorted(base.rglob("*.kt"), key=lambda p: p.as_posix()):
            yield path, path.relative_to(base).as_posix()


def build():
    used = {name: [] for name, _, _ in PIECES}
    bare = []
    cards = []
    for path, rel in sources():
        if rel in ("ui/components/SkinSurfaces.kt", "ui/theme/NuvioSkin.kt"):
            continue
        text = path.read_text(encoding="utf-8")
        cards += [f"{rel}:{line}" for line in plain_cards(rel, text)]
        themed = False
        for name, _, pattern in PIECES:
            count = len(re.findall(pattern, text))
            if count:
                used[name].append((rel, count))
                themed = themed or name in ("Panels", "Dialogs and menus")
        if WINDOW.search(text) and not themed:
            bare.append(rel)
    return used, bare, cards


def render(used):
    lines = [
        "# Theme surfaces",
        "",
        "Generated by `scripts/gen_theme_surfaces.py`; don't edit it by hand. Every place that draws something the theme",
        "owns, so nothing has to be found again for the next theme: `docs/THEMES.md` says how to add one.",
        "",
        "Beside these, every screen's plain colours (`NuvioTheme.colors`, `Mui`) follow the theme by themselves.",
        "",
    ]
    for name, what, _ in PIECES:
        rows = used[name]
        lines += [f"## {name}", "", f"{what}. {sum(c for _, c in rows)} in {len(rows)} files.", ""]
        folder = None
        for rel, count in rows:
            head, _, tail = rel.rpartition("/")
            if head != folder:
                folder = head
                lines.append(f"- `{head or '.'}/`")
            lines.append(f"  - `{tail}`" + (f" ×{count}" if count > 1 else ""))
        lines.append("")
    lines += ["## Not themed, on purpose", "", "Windows that keep one look in every theme.", "", "| File | Why |", "|---|---|"]
    lines += [f"| `{rel}` | {why} |" for rel, why in sorted(ON_PURPOSE.items())]
    return "\n".join(lines) + "\n"


def main():
    used, bare, cards = build()
    problems = [f"{rel}: opens a window (Dialog/Popup) without a themed piece. Draw its body with skinPanel or "
                "NuvioDialog, or name it in ON_PURPOSE." for rel in bare if rel not in ON_PURPOSE]
    problems += [f"{rel}: in ON_PURPOSE but no longer needs to be; remove it." for rel in ON_PURPOSE if rel not in bare]
    problems += [f"{at}: a card filled by hand. Use Modifier.skinCard(shape, fill), so every theme draws it." for at in cards]
    text = render(used)
    if "--check" in sys.argv:
        if not OUT.exists() or OUT.read_text(encoding="utf-8") != text:
            problems.append("docs/THEME_SURFACES.md is out of date: run python3 scripts/gen_theme_surfaces.py")
    else:
        OUT.write_text(text, encoding="utf-8")
        print(f"Wrote {OUT.relative_to(ROOT)}")
    if problems:
        print("\n".join(problems))
        sys.exit(1)


if __name__ == "__main__":
    main()
