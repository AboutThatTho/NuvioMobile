# Themes

A theme decides how menus, buttons, panels and highlights are drawn. It never moves, renames or removes anything.
There are three: **Classic** (the look the app always had), **Glass** (dark, neutral see-through panels with a soft
rim, after Apple TV's side menu) and **Material** (soft pastels of the accent, bolder headings, after Android). Settings › Appearance & Themes picks one for the launcher and one for Settings, apart from each
other. Both are kept per profile (`launcher_skin`, `settings_skin` in `ThemeDataStore`).

In the code a theme is a **skin** (`AppSkin`, `NuvioSkin`), because `AppTheme` is already the accent colour. The two
are independent: any accent colour works with any theme. So is Settings Style, which only changes the layout.

## Where things are

| Piece | File |
|---|---|
| The list of themes | `domain/model/AppSkin.kt` |
| **Everything a theme changes, one table of plain values per theme** (`SkinSpec`) | end of `ui/theme/NuvioSkin.kt` |
| The pieces that draw it: panels, control edges, highlights | `ui/components/SkinSurfaces.kt` |
| The blurred copy behind a panel | `ui/components/SkinFrost.kt` |
| How a table names a colour (`SkinTone`), and how it is worked out for the accent in use | `ui/theme/SkinTone.kt` |
| Every shared part in every theme, on one page | `ui/screens/settings/ThemeSamplePage.kt`: Settings › Debug, test builds only |
| Which theme a screen gets | `ui/theme/Theme.kt`: `NuvioTheme` (launcher), `SettingsTheme` (settings routes in `NuvioNavHost.kt`) |
| The picker | `ui/screens/settings/ThemePickerSettings.kt` |
| Every place that uses them | `docs/THEME_SURFACES.md` (generated) |

Screens never ask which theme is on. They read `NuvioTheme.colors` and draw with the shared pieces.

## Adding a theme

1. Add a value to `AppSkin`.
2. Write its `SkinSpec` at the end of `NuvioSkin.kt` and name it in `NuvioSkins.spec`. Only set what differs from
   Classic; each value says what it changes.
3. Name and describe it: `theme_<name>` and `theme_<name>_desc` in `strings_launcher.xml`, used in
   `ThemePickerSettings.kt`. The compiler points at the places.
4. Look at Settings › Debug › Theme samples on a TV and a phone, then walk through `docs/THEME_SURFACES.md`.
5. Give it a picture: a line in `ThemePicturesTest`, which draws that page in every theme and compares it with the saved picture
   in `app/src/test/resources/theme-pictures`. It fails when a shared part looks different. Meant to? Delete the picture, run the
   test to save a new one, look at it and commit it with the change.

A `SkinSpec` holds values only, never code, so a theme someone made is read from a file (`docs/THEME_FILES.md`), and is a `MyTheme` beside the built-in `AppSkin`s:

- **Colours** are a `SkinTone`: typed in (`Fixed`), the accent (`Accent`) or its ring (`Ring`), a tone of its hue
  (`Hue`, or `Pastel` as Android's Material mixes it), a mix of two (`Mix`), or one of these at another strength (`Clear`). A panel's fill is a `SkinPaint`: one
  tone, or a few running into each other.
- **Corners, rings and growth** are its `SkinParts`: buttons and tabs, rows, text boxes, dialogs, tiles. The shared
  parts (`docs/THEME.md`) read them, so no page changes. `ThemeSamplePageTest` draws a trial theme with all of them
  different.
- **The page's light** is a `SkinPageLight`, and its heading font a `SkinFont`, one of the fonts in the app.

`SkinParts` also has the room inside dialogs and menus (`panelRoom`, `menuGap`). Not a theme's to choose, so that nothing on a
page moves with it: the heights of tabs and buttons, and the pages' own spacing (`NuvioTheme.spacing`).

Every surface in that list changes with it. If the new theme needs something no theme has changed before, add a value to
`SkinSpec` and `NuvioSkin` with Classic's look as its default, and read it in the shared part that draws it.

## Drawing something new

| Drawing | Use |
|---|---|
| A dialog or a menu | `NuvioDialog`, `NuvioMenuDialog` (`docs/THEME.md`) |
| The body of any other panel | `Modifier.skinPanel(shape, …)` with its `kind`: `FLOATING` over a page, `OVER_VIDEO` beside a picture that plays, `RESTING` for what stays on screen, `IN_PAGE` for part of a page |
| A card or tile in a page | `Modifier.skinCard(shape, fill)`, never `clip` and `background` by hand |
| A highlighted button, row or tile | `skinFocusFill(…)` for its fill and `skinControlRing(…)` for its edge. Posters and other artwork keep `NuvioTheme.focusRing` |
| Rows and tiles set into a card | `NuvioTheme.colors.Inset` |
| A page's background | `Modifier.pageBackground()`; `Background` where artwork fades into it |
| Artwork that fills a page | `Modifier.underSideMenu()` after its size |

Then run `python3 scripts/gen_theme_surfaces.py`. CI fails when the list is out of date, or when a file opens its own
window (`Dialog`, `Popup`) without a themed piece, or fills a card by hand. A window meant to look the same in every theme is named in that
script with the reason.

## The highlight

Two kinds, both strong enough to see from across a room. `NuvioSkinTest` checks their contrast with every accent.

- Where the text changes colour with the highlight (menus, the side menu, Settings' list): `navFocus`, a solid light
  fill with dark text.
- Everywhere else: `FocusBackground` under white text, with a bright ring at least 2 dp wide (`controlFocusRing`). The
  same fill without the ring marks what is picked but not highlighted. Glass adds a glow round cards and posters.

In Glass the tab you are on is outlined in the accent colour (`outlinedTabs`) instead of filled.

## Glass's colour

The glass itself has no colour: panels, cards and the page are neutral and nearly black. What colour there is comes from
behind it: a page's artwork, the highlighted show's picture in the guide, the highlighted game's team colours on Sports
(`litPages`, `livetv/mui/MuiGlass.kt`). Live TV and Sports keep a background picked in their own settings.

## The side menu

With `sideMenuPill` the older side menu floats over the page. The page's content still starts beside it, but its paint
and artwork run under it to the edge of the screen, through `LocalPageUnderMenu` (set in `NuvioNavHost.kt`). Classic
keeps its solid bar.

## What Glass costs

- **Nothing is blurred live.** When a floating panel opens, one copy of the page is taken at an eighth of its size,
  blurred once off the main thread and then only drawn, like a picture. Nothing is taken again while the panel is open.
  Its colours are strengthened, as blurring greys them, and its brightness is capped, so light text stays readable
  over a white page.
- No blur at all in Performance Mode (small boxes), before Android 8, over video, or for the side menu's pill: those are
  only see-through.
- The guide's backdrop is the show's picture loaded 96 pixels wide and blurred once per show; none in Performance Mode.
- The glow round a card is a few fading outlines, or a shadow for posters (off in Performance Mode).
- The page's glow is one gradient painted in the page's own fill, so there is no extra layer.
- With Glass on, the modern side menu's live blur is off.
- In Classic the open modern side menu and Live TV's side panels are blurred live from Android 12, and over one copy (`darkGlassPanel`) before it.
- Pure Black Surfaces stays black in every theme; only the rim is the theme's.

The frost follows the approach of [VesperTV](https://github.com/NoXqc/VesperTV); the look borrows from
[Glassio](https://github.com/mohammadmrh12/glassio) and [Nuviofy](https://github.com/jyan1992/nuviofy). All are GPL-3.0.

## Where Material comes from

It follows Android's Material 3 Expressive, dark. The colours are written as `SkinTone.Pastel`, in Google's own terms: a
chroma (how colourful) and a tone (how light) of the accent's hue, equally strong to the eye for every accent. Tones and
chroma start from the Expressive scheme of Google's 2025 colour spec (material-color-utilities), a little lighter, as a TV
shows the darkest tones as black. Rules for changing it:

- **Never plain grey.** Page, cards, panels and quiet text all carry the accent's hue; `NuvioSkinTest` checks it.
- **Muted, not vivid.** Surfaces stay at a chroma of 12 to 24; the light pastel is only for the highlight and the accent.
- **The side menu is coloured**, like Material's vibrant floating toolbar: a pill of the accent's container colour, the
  same open and closed (`fillResting`, `SkinPanelKind.SIDE_MENU`), with a lighter spot on the page you are on.

The colours follow the accent picked in Settings, not the artwork on screen: changing every colour in the app with each
picture would redraw every screen. A white or grey accent gives a soft violet, as [m3-home](https://github.com/saranshma/m3-home)
(MIT) does; the filled highlight and the heading font (Roboto Flex, OFL 1.1) are from there too. Material has nothing
see-through and nothing blurred.

## App tiles

A theme also picks what is behind the logos of Nuvio Launcher Icons (`appTiles`, `core/apps/AppTileLook.kt`): Classic the
pack's own very dark tile, Glass see-through dark glass with a light edge, Material a pastel of each app's own colour. The
pack's pictures are a logo on a tile, as two layers. Pictures from the app itself or another pack stay as they are.

## See-through colours

Glass's cards and edges are white at about a tenth of its strength. `copy(alpha = 0.6f)` on one makes it nearly white:
use `faded(0.6f)`, and over a picture or video `solidCardColor` (`Mui.CardSolid` on the redesigned pages), from
`ui/theme/SeeThrough.kt`. The theme check names any place that doesn't.
