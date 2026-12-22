# Theme and UI rules

Every screen, dialog and menu follows these rules, whoever writes it (a person or an AI). If something you need
isn't covered, extend the shared piece named here instead of drawing your own.

## 1. Nuvio's stock theme, for everything

Owner, Dec 15: the app uses Nuvio's stock theme for everything, with no exceptions. Upstream screens stay as
upstream draws them; our screens, menus, dialogs and panels are drawn the way Nuvio draws its own. When in doubt,
find the nearest upstream screen and match it.

- Colours, spacing, corner radii, shapes, text styles, sizes and the focus ring come from `NuvioTheme`
  (`ui/theme`): `NuvioTheme.colors`, `.spacing`, `.radii`, `.shapes`, `.textStyles`, `.sizes`, `.focusRing`.
- No colour, size or font literals in a screen. A value the theme doesn't have goes into `ui/theme` with a name,
  or, for a single feature's palette, into that feature's named set (`SportsLook`, `GuideColors`, `OneTubeColors`)
  until Step 6 of `docs/CLEANUP_PLAN.md` folds those into the theme.
- Dialogs, panels, menus and highlights are drawn by the shared pieces, so that they follow the theme the user picked
  (Classic or Glass): `docs/THEMES.md`, checked by `scripts/gen_theme_surfaces.py`.
- Layout follows Nuvio's: its Home layouts, its settings rows on settings pages, its cards and rows elsewhere.

## 2. Menus are Nuvio's menus

Every menu of actions is drawn the way Nuvio draws its own (upstream's Profile Options is the model). The owner
tried the app tile's launcher style for menus on Dec 15 and chose stock Nuvio: don't bring it back.

- A `NuvioDialog`: the item's name as its title, an optional line under it.
- One full-width Nuvio button per action (card colour; white with dark text when focused), stacked with a gap.
  Text only, no icons. An optional short value at the end, an optional short line under the label.
- The first row has focus when the menu opens. The list scrolls when there are more rows than fit, and focus
  carries the scroll.

**Use it, don't redraw it:** `NuvioMenuDialog` with one `NuvioMenuRow` per action, and `NuvioMenuHeading` over a
group, in `ui/components/NuvioMenu.kt`. `InstalledAppActionsDialog.kt` is the model to copy.

```kotlin
NuvioMenuDialog(title = item.name, onDismiss = onDismiss) {
    NuvioMenuRow(stringResource(R.string.action_play), onClick = { onDismiss(); onPlay() },
        modifier = Modifier.focusRequester(first))
    NuvioMenuRow(stringResource(R.string.action_more), onClick = { showMore = true })
}
```

What counts as a menu: long-press (hold OK) menus, options and "⋯" menus, context menus on a channel, poster,
episode, app or row. Episode options is upstream's own full-screen overlay and stays as upstream draws it.

What isn't: settings pages (Nuvio's settings rows), confirmations, text entry and forms (`NuvioDialog`), and
full-screen pickers. The launcher's own panels (Change icon, the phone setup) are `NuvioDialog`s with
`NuvioMenuRow` buttons; the old launcher panel look (`LauncherPanel.kt`) is gone.

Menu rules:

- Labels are short, in Title Case (`CLAUDE.md`), one line.
- A row that opens another menu opens another `NuvioMenuDialog`. Back returns to the menu it came from with that
  row focused. The parent stays drawn in place; it doesn't reload or jump to the top.
- An action that leaves the menu calls `onDismiss()` first, then does its work.
- Pass `onHome` so the Home key closes the menu.
- More under the menu's name (a time, badges) goes in `NuvioMenuDialog(details = { ... })`.
- Missing something? Add a parameter to `NuvioMenuRow` (it has `value`, `description`, `enabled`, `onLongClick`).
  Don't copy it into a new row. `NuvioMenuRow` takes phone taps itself (`mobileTap`).

## 3. Other dialogs use `NuvioDialog`

Confirmations, text entry, forms and messages use upstream's `NuvioDialog` (`ui/components/NuvioDialog.kt`).
`LiveDialog` (Live TV) and `SportsDialog` (Sports) are being replaced in Step 6: don't add new uses.

## 4. Focus (TV remote)

- Everything that can take focus shows it: artwork with the theme's focus ring (`NuvioTheme.focusRing`), buttons and
  rows with `skinControlRing` and `skinFocusFill` (the same ring in Classic, a lighter fill in Glass).
- Request focus with `tryRequestFocus()` (`ui/util`), never `runCatching { requestFocus() }.isSuccess`.
- No dead ends: every screen can be left with the D-pad and Back. Back returns focus to where it came from.

### Tabs

- Every strip of tabs or filter chips uses Nuvio's tab, the look of Library's Saved / Cloud / Servers:
  `NuvioTab` (`ui/components/NuvioTabs.kt`). Selected: `FocusBackground`; the rest: `BackgroundCard`; text
  `TextPrimary`; the TV button's own focus (it lifts 10% and turns white). No accent fills, rings or underlines.
- An icon, logo or count goes in `leading` / `trailing`; an icon-only filter uses `NuvioTabSurface`. A strip whose
  focus the page moves itself (drawn, not focusable) uses `NuvioTabLook`.
- A scrolling strip keeps `NUVIO_TAB_LIFT_ROOM` in its content padding and is at least the tab's lifted height, so a
  focused tab isn't cut off. Space tabs with `NuvioTheme.spacing.md`. A strip of long names (nuTube's search
  suggestions, its Pinned line) passes `lift = false`: 10% of a long name covers the tab beside it.
- A second row under a strip of tabs (Calendar's All / Shows / Movies, Sports' days) uses `NuvioSubTab`: the name,
  an accent line under the selected one, `FocusBackground` and the focus ring when focused.
- Tabs that share one bubble (Calendar's Agenda / Week / Month) are `NuvioTab`s with `restColor = Color.Transparent`
  on a `BackgroundCard` pill drawn behind them (not clipped, so the focused tab can lift). An icon-only button
  beside tabs (Refresh) is a `NuvioTabSurface` at `NUVIO_TAB_ROUND`.
- Scout's pages have their own tabs, words and round icon buttons (`ScoutTabs`, `ScoutWord`, `ScoutCircle` in
  `ui/screens/scout/ScoutPageParts.kt`), at the owner's request: focused is white with dark text inside the focus
  ring, without the lift. Resting colours are the ones above; round buttons are see-through, never glass.
- Upstream's own tab strips (Settings top bar, season tabs, profile editor) and Music's are theirs:
  leave them as they are.

## 5. Text and phones

- All visible text is in string resources (`docs/INDEX.md`, "Strings"). No hard-coded English in Kotlin.
- Phone-only changes are gated with `MobileMode.scaffoldShown`; taps use `Modifier.mobileTap`. The TV must not
  change (`mobile/README.md`).

## 6. Menus moved (Step 6)

Every menu of actions is a `NuvioMenuDialog`: apps (Home, Apps page, side menu), posters, Home posters,
Continue Watching, seasons, Play manual override, profile options, the Live TV guide's channel menu and action
menus (`MenuItem` and `MenuHeader` are `NuvioMenuRow` and `NuvioMenuHeading`), Live TV search's channel menu,
the backup channel menu, the Recordings menu (`RecordingActionDialog`), the Calendar's menu, the Live TV
overlay's record and future-show menus, On Demand's download menu, the Sports network menu, server options, a
network recording place, and Usenet source options.

Home row options is a settings sheet (values and switches), so it stays a `NuvioDialog` with settings rows.
Choice lists (audio track, screen size, sleep timer) and Sports' pop-ups use `LiveDialog` and `SportsDialog`,
which draw `NuvioDialog`'s frame (Sports keeps the game's team-colour band on top).

### The redesigned pages (NuvioPlusIPTV 1.2.0)

Live TV, Sports, On Demand, Recordings, Downloads and Calendar keep NuvioPlusIPTV's redesign (`Mui*.kt`, colours in
`Mui`). Only the pages do: everything that opens over them is Nuvio's. `MuiMenu`, `MuiDialogFrame`, `MuiSidePanel`,
`MuiConfirmDialog` and the rest in `livetv/mui/MuiNuvioMenus.kt` keep upstream's names, so its code ports easily, but
draw `NuvioMenuDialog`, `NuvioDialog` and Nuvio's rows: text only, no icons. When taking a later release, keep this file
and leave out upstream's versions of those functions. `AppColors` (`ui/theme/Theme.kt`) gives a pop-up the app's colours
when the page under it has its own. A logo or picture in a menu row goes in `NuvioMenuRow`'s `leading`.

nuTube's comments panel (`NuTubeComments`) is laid out like YouTube's phone app, on black (owner, Dec 22).

## 7. No new hard-coding (checked)

`scripts/check_hardcoded.py` runs in the CI test build and fails when a Kotlin file gains any of:

- **text**: English written into the UI (`Text("…")`, `label = "…"`, `contentDescription = "…"`, a toast). Use a
  string resource.
- **sizes**: a text size written out (`14.sp`). Use `MaterialTheme.typography`.
- **colours**: a colour written out (`Color(0xFF…)`, `Color.White`). Use `NuvioTheme.colors`.

What's already there (and what a NuvioPlusIPTV release brought in, taken in when it was ported) is the baseline (`scripts/hardcoded_baseline.txt`, counts per file); the theme pass removes
it screen by screen, then `python scripts/check_hardcoded.py --update` lowers the baseline. Never raise it to
let new hard-coding in. Meant on purpose (a QR code's white, a brand's colour): mark the line
`// theme-check: ok: <why>`. A file that is a table of colours (team colours) has `theme-check: off` at the top.
Run it before committing a UI change: `python scripts/check_hardcoded.py`.
