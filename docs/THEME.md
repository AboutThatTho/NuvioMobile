# Theme and UI rules

Every screen, dialog and menu follows these rules, whoever writes it (a person or an AI). If something you need
isn't covered, extend the shared piece named here instead of drawing your own.

## 1. The base is Nuvio's theme

- Colours, spacing, corner radii, shapes, text styles, sizes and the focus ring come from `NuvioTheme`
  (`ui/theme`): `NuvioTheme.colors`, `.spacing`, `.radii`, `.shapes`, `.textStyles`, `.sizes`, `.focusRing`.
- No colour, size or font literals in a screen. A value the theme doesn't have goes into `ui/theme` with a name,
  or, for a single feature's palette, into that feature's named set (`SportsLook`, `GuideColors`, `OneTubeColors`)
  until Step 6 of `docs/CLEANUP_PLAN.md` folds those into the theme.
- Layout follows Nuvio's: its Home layouts, its settings rows on settings pages, its cards and rows elsewhere.

## 2. Menus use the launcher menu style

This is the one exception to "Nuvio's look everywhere". Every menu of actions looks like the app tile's
long-press menu:

- A dark glass panel with a thin light edge, centred. The item's name at the top in large bold type, with an
  optional small line under it.
- One full-width rounded row per action, stacked with a small gap. Each row: a square icon tile at the left,
  the label, and at the right a chevron (`›`) when the row opens another menu, or a short value in small capitals.
- The focused row gets the theme's blue focus ring (2 dp) and a faint blue fill. It doesn't grow. The first row
  has focus when the menu opens.
- The list scrolls when there are more rows than fit, and focus carries the scroll.

**Use it, don't redraw it:** `LauncherMenuDialog` with one `LauncherRow` per action, in
`ui/components/LauncherPanel.kt`. `InstalledAppActionsDialog.kt` is the model to copy.

```kotlin
LauncherMenuDialog(title = item.name, onDismiss = onDismiss) {
    LauncherRow(stringResource(R.string.action_play), icon = Icons.Default.PlayArrow,
        onClick = { onDismiss(); onPlay() }, modifier = Modifier.focusRequester(first))
    LauncherRow(stringResource(R.string.action_more), icon = Icons.Default.Tune, chevron = true,
        onClick = { showMore = true })
}
```

What counts as a menu: long-press (hold OK) menus, options and "⋯" menus, context menus on a channel, poster,
episode, app or row, and short lists of choices opened from one of those (Change icon, Change background).

What isn't: settings pages (Nuvio's settings rows), confirmations, text entry and forms (`NuvioDialog`), and
full-screen pickers.

Menu rules:

- Every action row has an icon. Labels are short, in Title Case (`CLAUDE.md`), one line.
- A row that opens another menu has `chevron = true` and opens another `LauncherMenuDialog`. Back returns to the
  menu it came from with that row focused. The parent stays drawn in place; it doesn't reload or jump to the top.
- An action that leaves the menu calls `onDismiss()` first, then does its work.
- Pass `onHome` so the Home key closes the menu.
- Missing something (a toggle, a badge)? Add a parameter to `LauncherRow`. Don't copy it into a new row.
  `LauncherRow` already has `value`, `valueContent`, `description`, `enabled` and `onLongClick`.

## 3. Other dialogs use `NuvioDialog`

Confirmations, text entry, forms and messages use upstream's `NuvioDialog` (`ui/components/NuvioDialog.kt`).
`LiveDialog` (Live TV) and `SportsDialog` (Sports) are being replaced in Step 6: don't add new uses.

## 4. Focus (TV remote)

- Everything that can take focus shows it, with the theme's focus ring (`NuvioTheme.focusRing`).
- Request focus with `tryRequestFocus()` (`ui/util`), never `runCatching { requestFocus() }.isSuccess`.
- No dead ends: every screen can be left with the D-pad and Back. Back returns focus to where it came from.

## 5. Text and phones

- All visible text is in string resources (`docs/INDEX.md`, "Strings"). No hard-coded English in Kotlin.
- Phone-only changes are gated with `MobileMode.scaffoldShown`; taps use `Modifier.mobileTap`. The TV must not
  change (`mobile/README.md`).

## 6. Menus still to move to the menu style (Step 6)

| Menu | File |
|---|---|
| Episode options | `ui/screens/detail/EpisodeOptionsOverlay.kt` (has its own style setting; the owner decides) |

Already in the menu style: apps (Home, Apps page, side menu), posters, Home posters, Continue Watching,
seasons, Play manual override, the Live TV guide's channel menu and action menus (`MenuItem` and
`MenuHeader` are `LauncherRow` and `LauncherSectionLabel`), the backup channel menu, the Calendar's
menu, the Live TV overlay's record and future-show menus, Sports pop-up rows and the network menu,
and server options.

Home row options is a settings sheet (values and switches), so it stays a `NuvioDialog` with
settings rows. Choice lists (audio track, screen size, sleep timer) move to `NuvioDialog` with the
dialog pass (`LiveDialog`, `SportsDialog`).

A menu row that needs a second line uses `LauncherRow(description = ...)`; more under the menu's
name (a time, badges) goes in `LauncherMenuDialog(details = { ... })`.
