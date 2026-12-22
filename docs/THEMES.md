# Themes

A theme decides how menus, buttons, panels and highlights are drawn. It never moves, renames or removes anything.
There are two: **Classic** (the look the app always had) and **Glass** (frosted, see-through panels with a light
rim, after Apple TV). Settings › Appearance & Themes picks one for the launcher and one for Settings, apart from each
other. Both are kept per profile (`launcher_skin`, `settings_skin` in `ThemeDataStore`).

In the code a theme is a **skin** (`AppSkin`, `NuvioSkin`), because `AppTheme` is already the accent colour. The two
are independent: any accent colour works with any theme. So is Settings Style, which only changes the layout.

## Where things are

| Piece | File |
|---|---|
| The list of themes | `domain/model/AppSkin.kt` |
| **Everything a theme changes, one table per theme** | `ui/theme/NuvioSkin.kt` |
| The pieces that draw it: panels, control edges, highlights | `ui/components/SkinSurfaces.kt` |
| The blurred copy behind a panel | `ui/components/SkinFrost.kt` |
| Which theme a screen gets | `ui/theme/Theme.kt`: `NuvioTheme` (launcher), `SettingsTheme` (settings routes in `NuvioNavHost.kt`) |
| The picker | `ui/screens/settings/ThemePickerSettings.kt` |
| Every place that uses them | `docs/THEME_SURFACES.md` (generated) |

Screens never ask which theme is on. They read `NuvioTheme.colors` and draw with the shared pieces.

## Adding a theme

1. Add a value to `AppSkin`.
2. Add a `NuvioSkin` for it to `NuvioSkins` in `NuvioSkin.kt`, and to `NuvioSkins.of`. Only set what differs from
   Classic; each value says what it changes.
3. Name and describe it: `theme_<name>` and `theme_<name>_desc` in `strings_launcher.xml`, used in
   `ThemePickerSettings.kt`. The compiler points at the two places.
4. Walk through `docs/THEME_SURFACES.md` on a TV.

Every surface in that list changes with it. If the new theme needs something no theme has changed before, add a value to
`NuvioSkin` with Classic's look as its default, and read it in `SkinSurfaces.kt`.

## Drawing something new

| Drawing | Use |
|---|---|
| A dialog or a menu | `NuvioDialog`, `NuvioMenuDialog` (`docs/THEME.md`) |
| The body of any other panel | `Modifier.skinPanel(shape, …)` with its `kind`: `FLOATING` over a page, `OVER_VIDEO` beside a picture that plays, `RESTING` for what stays on screen, `IN_PAGE` for part of a page |
| A highlighted button, row or tile | `skinFocusFill(…)` for its fill and `skinControlRing(…)` for its edge. Posters and other artwork keep `NuvioTheme.focusRing` |
| Rows and tiles set into a card | `NuvioTheme.colors.Inset` |
| A page's background | `NuvioTheme.colors.Page`; `Background` where artwork fades into it |

Then run `python3 scripts/gen_theme_surfaces.py`. CI fails when the list is out of date, or when a file opens its own
window (`Dialog`, `Popup`) without a themed piece. A window meant to look the same in every theme is named in that
script with the reason.

## What Glass costs

- **Nothing is blurred live.** When a floating panel opens, one copy of the page is taken at an eighth of its size,
  blurred once off the main thread and then only drawn, like a picture. Nothing is taken again while the panel is open.
  Its brightness is capped, so light text stays readable over a white page.
- No blur at all in Performance Mode (small boxes), before Android 8, over video, or for the side menu's pill: those are
  only see-through.
- The page's glow is one gradient painted in the page's own fill, so there is no extra layer.
- With Glass on, the modern side menu's live blur is off.
- Pure Black Surfaces stays black in every theme; only the rim is the theme's.

The frost follows the approach of [VesperTV](https://github.com/NoXqc/VesperTV); the look borrows from
[Glassio](https://github.com/mohammadmrh12/glassio) and [Nuviofy](https://github.com/jyan1992/nuviofy). All are GPL-3.0.
