# UI audit: report

Branch `ui-audit`, from `1.3.0-brock` at `fee79d576c`. Every finding is in `FINDINGS.md`, every page in `COVERAGE.md`, every choice for the owner in
`DECISIONS.md`.

## Findings

74 findings:

- **71 fixed.** Each says in `FINDINGS.md` how that was seen. Not seen in the app: UI-030 (Live TV's info bar), UI-034 (menus' fade; seen in the
  tests' saved pictures), UI-041 (nuTube's name in Arabic), UI-051 (cut-off text ends with dots), UI-063 (a message over the phone's TV bar),
  UI-072 (Discover's button names), UI-073 (a menu at the screen's side) and UI-074 (the Chapters heading). Tests prove UI-041, 051, 072 and 073.
- **1 blocked** (UI-036: an actor's tap works in a test, but the page it opens needs a TMDB key).
- **2 not a bug** (UI-013, UI-060).

Full suite on the final code: 8,946 tests, 0 failures. All script checks pass.

## After the audit

- Every recommendation in `DECISIONS.md` was carried out, and the small things listed here before, except "Groups Today", which stays 40 dp tall.
  Done but not seen in the app: the guide's rows sideways, the player's Sources heading, Grid Home's heading and Arabic times.
- `1.3.0newell` and `1.3.0` were merged in, with #139 (the real HDR or Dolby Vision tag on a source) and #140 (Home's preview). The pages they
  changed were looked at again on the five setups; that gave UI-063 to UI-074.

## What changed

- **Touch:** small round buttons, tabs and Music's buttons take a tap on 48 dp, on pages drawn smaller too. An actor's photo and the colour picker's
  buttons answered no tap at all. A tap on an empty part of the open side menu pressed the page behind it.
- **Readable words:** a title's description, LIVE on game cards, Home's clock on a white picture, Live TV's info bar, the player's seek time and age warnings, Music over a picture.
- **Lining up:** headings with their cards, Search's box with its tabs and results, top bars with the menu's button (also after a turn), the source list, Sports' right edge, See All and the Library's columns.
- **Cut off:** lists in the player, menus, Settings, the gear panel and League Networks fade out. League tables on a tablet show whole names.
- **Arabic and Hebrew:** row titles, picture shades, Sports rows and nuTube's name.
- **One way of doing things:** Live TV's clock setting everywhere, Title Case settings, one word for one thing, the theme's background on Apps, See All, Collections and Downloads.

## Checks added

All run in `ui-checks.yml` on every push. Each was seen to fail on a deliberate mistake, which was then taken out.

| Check | The mistake it caught |
|---|---|
| Every page has a page test that runs in CI (`check_page_tests.py`) | a page left out |
| Lists of old exceptions may only shrink (`check_baselines.py`) | a longer list |
| Edges line up (`PageEdgesTest`, `Alignment.kt`) | Sports' heading moved by 4 dp |
| The remote reaches everything (`EveryScreenTest`) | Down and Left swallowed |
| Saved pictures of menus and dialogs on five setups | a changed picture |
| Taps are 48 dp and don't crowd | a smaller button |
| Top bars level with the menu's button | Home's bar moved on a tablet |
| A button given a spoken name keeps its press | the old code: 3 found |
| nuTube's name in Arabic; shade under a title; LIVE; league tables | the old values |

**For the owner:** mark *Theme and code map* and the *Page tests* jobs as required in the repository's branch settings.

## Blocked here

- Person, Studio and More Like This: the local test build has no TMDB key. The actor's tap is proven by a test only.
- Cameras (none set up), VPN (hides itself from pictures), multiview (needs two streams), sign-in (would sign the test app out), the update banner
  (test builds never offer one).

## Not tested

135 of the 525 boxes in `COVERAGE.md` were not looked at. A page left out on one setup was nearly always seen on another. Never seen on any setup:

- Recordings with recordings in it, the PIN page, the profile editor.

Seen on the TV or an upright phone (Speed and Chapters only in a page test), but on few of the other setups:

- Live TV: Groups, the Record menu, a playlist's On Demand page and the player on touch devices (one stream, so it was mostly left closed).
- Players: Speed and Chapters, the small window, and the panels on a tablet.
- Signing in to Music, Watch party, sync pages, the setup wizard, nuTube comments.
- Classic and Material themes, Arabic, German and large text on every setup; no internet on touch devices.
- See All, Collections and its editor on the TV (their phone pages are fine).

Only a real device can show: how the remote feels, reaching with one hand, TVs that crop the picture, smoothness, and video playback.

## Small things left alone

- "Groups Today" in the guide is 40 dp tall.
