# UI audit, fix and prevention plan

A complete job for an AI coding agent: find the UI problems on TV, phone and tablet, fix them, and add checks that stop them coming back.
The prompt to start it is at the end. Delete this file, and its line in any other doc, when the job is finished and the owner agrees.

## 1. Goal and limits

**Look for:** things that don't follow the theme, things that don't line up, controls that are hard to touch on a phone or tablet,
controls the TV remote can't reach or that don't show their highlight, text or buttons cut off or covered, and the same thing drawn differently on different pages.

**Done means all of these:**

1. Every line of the coverage table is `checked`, or `blocked` with a reason.
2. Every finding is `fixed`, `owner decision`, or `not a bug`, each with evidence.
3. Every fix has a before and after picture, and a test that failed before it, or a note saying why no test can catch it.
4. The prevention checks in phase 5 run in CI and have been seen to fail on a deliberate mistake and pass without it.
5. The final report says plainly what was not tested.

**Not part of the job:** new features, new settings, redesigns, changes to how playback or data works, and rewriting code that looks right on screen.

**Already decided, so don't ask:** the rules in section 3; fixing clear breaches of them without asking; making small commits on the work branch.

**Owner decisions, so don't do them:** changing a page's layout or navigation, removing something, picking between two designs that both follow the rules, or
changing how a shared part looks across the whole app. Write these in `docs/ui-audit/DECISIONS.md` with a picture, the options and a recommendation, then carry on with other work.

## 2. Facts about this project

Checked when this plan was written. If the code disagrees, trust the code and correct this section.

**Read first:** `CLAUDE.md`, `docs/INDEX.md`, `docs/THEME.md`, `docs/THEMES.md`, `app/src/main/java/com/nuvio/tv/mobile/README.md`, and sections 4 to 6 of `docs/LAUNCHER_RULES.md`.
Follow their advice on searching: grep `docs/MAP.md` and `docs/HELPERS.md`, don't read them whole.

**Which layout shows** (`mobile/MobileMode.kt` decides, and nothing else should):

| Setup | Layout | Test qualifiers |
|---|---|---|
| TV, 1080p, remote only | TV | `w960dp-h540dp-land-television-xhdpi` |
| Phone upright | Phone | `w411dp-h924dp-port-xhdpi` |
| Phone sideways | Smaller TV layout, with touch | `w740dp-h360dp-land-xhdpi` |
| Tablet upright | Phone layout on a big screen | `sw800dp-w800dp-h1280dp-port-xhdpi` |
| Tablet sideways | TV sizes, with touch | `sw800dp-w1280dp-h800dp-land-xhdpi` |

A tablet counts as one only if it has a real touchscreen. In tests, set `MobileMode.touchscreen`, and put it back afterwards.

**Themes:** Classic, Glass and Material (`AppSkin`). Settings > Debug > Theme samples shows the shared parts in one place.

**Checks that exist:**

- `scripts/check_hardcoded.py`, `check_shared_parts.py`, `check_clipping.py`, `check_synced_settings.py`, `gen_theme_surfaces.py --check`, `gen_map.py --check`.
  The first four passed when this was written. The first two and the fourth allow old exceptions listed in `scripts/*_baseline.txt`.
- `assertNothingCutOff` and `assertTapsFit` in `app/src/test/java/com/nuvio/tv/ui/testing/NothingCutOff.kt`. `DiscoverPagesTest` is the example to copy.
  `assertTapsFit` only fails under 24 dp.
- `ThemePicturesTest` compares the theme sample page with saved pictures.

**The gap to close:**

- The theme scripts run only in `livetv-build.yml`: a version tag or a manual run.
- `launcher-quick-check.yml` skips this repository on purpose, and only checks the code map and the compile.
- `pr-full-debug-build.yml` runs on pull requests into `dev`, and tests only `com.nuvio.tv.updater.*`.
- No workflow runs most of the UI page tests.

**Traps:**

- A debug build has the **same app ID as the real app** (`com.nuvio.tv.launcher`). Always build with `-PlivetvDebugAppId=com.nuvio.tv.launcher.audit`.
- Builds hold ARM code only. An x86_64 emulator needs `-PlivetvTestAbi=x86_64` in place of `-PdevAbi`; this hasn't been tried for this plan, so check that the APK
  contains `lib/x86_64`. If it doesn't work, use an ARM emulator, or an x86_64 image that runs ARM apps.
- `.gitignore` ignores `scripts/*` except listed files. A new script needs its own `!scripts/<name>` line.
- `gen_map.py --check` crashes in a fresh clone until the base commit is fetched:
  `git fetch --depth=1 https://github.com/homelessbrian/NuvioPlusIPTV.git "$(cut -d' ' -f1 UPSTREAM_BASE)"`
- Unit tests and builds must use the same `-P` flags, or everything recompiles.
- `docs/LAUNCHER_RULES.md` section 5 names tests that sometimes fail in a full run. Run those alone before calling them broken.
- The original Nuvio screens keep their layout and written-out sizes. A baseline entry is a clue, not a bug: change it only if it looks or behaves wrong.
- The small highlight growth on TV, team colours, brand logos and nuTube's black comments panel are deliberate.

## 3. The rules to judge by

`docs/THEME.md` comes first. These fill its gaps, and phase 5 adds them to it.

| Rule | Passes when |
|---|---|
| Touch size | The area that takes the tap is at least 48 x 48 dp on a phone or tablet. The picture inside it may be smaller |
| Touch spacing | Two touch areas don't overlap |
| Lined up | Things meant to share an edge or centre are within 1 dp. Text beside an icon is centred on it by eye as well, since fonts have uneven space above and below |
| Page edges | Titles, tabs and the first card of each row start at the page's margin, unless `docs/THEME.md` says otherwise |
| Spacing, colours, corners, text | From `NuvioTheme` or a shared part |
| Same job, same look | Menus, dialogs, tabs, buttons, cards, empty pages and errors use the shared part for that job |
| Remote | Every control can be reached and left with the D-pad, exactly one thing is highlighted, and Back returns to where it came from |
| Touch actions | Nothing needs a remote key or hover. Anything under press and hold is either also reachable another way or listed as an owner decision |
| Fits | Nothing is cut off or covered at text size 1.3, or with long names. At 2.0 on a phone every control can still be reached |
| Phone edges | Nothing sits under the status bar, camera cut-out, navigation bar or keyboard |
| Tablet | No stretched controls, very long text lines or large accidental gaps |
| Languages | German (long words) and Arabic (right to left) fit and mirror correctly on the main pages |
| Contrast | Text is at least 4.5:1 against what is behind it, large text and icons 3:1. A theme colour that fails is an owner decision |

**Measuring touch size:** Compose can accept taps slightly outside what is drawn. So a control drawn under 48 dp is a candidate, not proof. Confirm by reading its touch
bounds in a test, or by tapping just outside it on the emulator. One candidate to start with: `MobileRowArrow` in `mobile/MobileHomeRows.kt`, drawn 48 x 36 dp.

**Severity**

- **High:** a control can't be used, reached or read, or the page traps the remote.
- **Medium:** plainly off-theme, out of line, hard to tap, or different from the same thing elsewhere.
- **Low:** polish few people would notice.

## 4. Working files

Keep these up to date as you go, so a new session can carry on from them:

- `docs/ui-audit/PROGRESS.md`: current phase, last thing finished, next step, commands that work on this computer, and anything blocked.
- `docs/ui-audit/COVERAGE.md`: one line per page, tab, menu, dialog and settings section, with a column for each of the five setups.
- `docs/ui-audit/FINDINGS.md`: the findings, in the form below.
- `docs/ui-audit/DECISIONS.md`: questions for the owner.
- `build/ui-audit/`: pictures and layout dumps. Git ignores this folder. Never commit pictures from it: they can show account details.

```
### UI-001 Short title
- Status: open | fixed (commit) | owner decision | not a bug (why)
- Severity: high | medium | low
- Seen on: setup, theme, language and text size
- Page and steps:
- Rule broken, with the measurement:
- Expected:
- Cause: file:line, and whether it is a shared part
- Also affects:
- Pictures: before, after
- Test:
```

One cause is one finding, however many pages show it.

## 5. The phases

Do them in order. Commit and update `PROGRESS.md` at the end of each phase, then go straight on.

### Phase 0: Set up

1. Make the branch `ui-audit` from the newest version branch (`1.3.0-brock` when this was written). If `ui-audit` exists, carry on from it.
   Get the submodules: `git submodule update --init --recursive`.
2. Run the six scripts from section 2 and the full unit suite. Record what already fails in `PROGRESS.md`, so it isn't blamed on later work.
   ```
   ./gradlew :app:testFullDebugUnitTest -q -PdevAbi=arm64-v8a -PlivetvDebugAppId=com.nuvio.tv.launcher.audit
   ```
3. Build and find the APK under `app/build/outputs/apk/full/debug/`:
   ```
   ./gradlew :app:assembleFullDebug -q -PdevAbi=arm64-v8a -PlivetvDebugAppId=com.nuvio.tv.launcher.audit
   ```
4. Start three emulators: Android TV at 1080p, a phone, and a tablet. Resizing one is not enough, because the app checks for TV mode and a touchscreen.
   Run `adb devices`, and use `adb -s <emulator serial>` in **every** command. Never touch a real device.
5. Install the app and get through setup on each. Don't make it the default launcher unless a page needs it. If a page needs an account, add-on or playlist, ask the owner to
   sign in on the emulator. Never ask for passwords, and never write them down. Mark such pages `blocked` until then and carry on.
6. Write a small capture script that takes a serial, a page name and a setup, and saves a picture plus a layout dump. Useful commands:
   ```
   adb -s S exec-out screencap -p > page.png
   adb -s S shell uiautomator dump /sdcard/ui.xml
   adb -s S shell wm density                                  # dp = px * 160 / density
   adb -s S shell input keyevent DPAD_DOWN
   adb -s S shell settings put system accelerometer_rotation 0
   adb -s S shell settings put system user_rotation 1         # 0 upright, 1 sideways on a phone
   adb -s S shell settings put system font_scale 1.3
   adb -s S shell am start -a android.intent.action.VIEW -d "nuvio://search?q=test" com.nuvio.tv.launcher.audit
   ```
   If the layout dump fails because the page keeps moving, turn animations off for the dump, then on again. `docs/LINKS.md` lists the links that open pages.

**Finished when** the app opens on all five setups and one picture and layout dump has been saved from each.

### Phase 1: Run today's checks in CI first

This stops new problems arriving during the audit. Add one new workflow, `.github/workflows/ui-checks.yml`. Leave the quick check's skip of this repository alone.

1. **Scripts job**, on every push and pull request: the "Code map" and "Theme check" steps of `livetv-build.yml`.
2. **Page tests job**, on pull requests, pushes to version branches and manual runs: use `.github/actions/android-setup`, with the empty properties files and throwaway signing key
   from `scripts/launcher_quick_check.sh`. Split the tests by package into a matrix that runs side by side.
   Check that the groups together cover every test that calls `assertNothingCutOff` or `assertTapsFit`, and `ThemePicturesTest`.
3. Cancel an older run of the same branch, give read-only permissions, and upload the test reports when it fails.
4. Fix tests that already fail for a real reason. Never skip, delete or loosen one to get green.

**Finished when** both jobs pass on GitHub. If you can't push, run the same commands locally and record that the workflow itself is untested.

### Phase 2: List every page

Build `COVERAGE.md` from `ui/navigation/Screen.kt`, `docs/INDEX.md`, `docs/THEME_SURFACES.md`, and searches for `NuvioDialog`, `NuvioMenuDialog` and `MobileSheet`. It must include:

- **Frame of the app:** side menu (both styles), top bar, gear panel, notifications, phone bottom bar, More sheet, back row, update banner.
- **Watching:** Home in all three layouts, Search, Library, title page, episodes, sources, person page, studio page, See All, collections and their editor, Discover pages.
- **Live:** Live TV guide, groups, channel menus, multiview, Sports, Calendar, On Demand, Recordings, Downloads.
- **Players:** movies and shows, Live TV, nuTube, Music, small window. Include every panel: audio, subtitles, sources, episodes, chapters, speed.
- **Other areas:** nuTube, Music, Apps, Cameras, watch party, Play on TV and the phone remote.
- **Setup and accounts:** welcome, setup wizard, sign-in, profiles and PIN, profile editor, sync pages.
- **Settings:** every section, every pop-up, and settings search.
- **States:** loading, empty, error, no internet, very long names, and one item versus many.

Skip pages nothing opens; `docs/LAUNCHER_RULES.md` section 6 names one (`PlaylistDownloadsScreen`).

### Phase 3: Find the problems

Change no app code in this phase.

1. **Pilot:** Home, a title page, Settings and the Live TV guide, on all five setups. Reread the findings: remove anything that isn't a rule breach or a real annoyance. Improve the capture script.
2. **Code scan:** go through the baseline files and search for small tap areas, off-theme values, hand-made parts, and `offset` or odd padding used to push things into place. Each hit is a candidate to look at on screen.
3. **Walkthrough:** every line of `COVERAGE.md` on every setup that has it.
   - **Look** at the picture itself, full size. Don't rely on the layout dump alone.
   - **Measure** edges, centres, gaps and touch areas from the dump.
   - **Use it.** On TV, go through every control in all four directions, then Back. On touch, tap, hold, swipe, scroll to the end, turn the device, and open the keyboard.
4. **Themes:** everything in Classic. In Glass and Material, the main pages and every kind of menu, dialog, tab, card and button.
5. **Large text, German and Arabic:** main pages, Settings, and shared menus and dialogs. Put the text size and language back afterwards.
6. **Side by side:** gather all the menus into one picture, then all dialogs, tabs, headers, buttons, cards, empty pages and errors. Most inconsistencies only show this way.
7. **Confirm** each finding a second time, find its cause in the code, and merge findings with the same cause.

**Finished when** the coverage table has no empty cells and every finding has steps, a rule, a picture and a cause.

### Phase 4: Fix

Order: high severity first, then shared parts, touch, alignment, single-page theme problems, and polish. For each cause:

1. Write a test that fails because of it.
2. Make the smallest fix, in the shared part if that is where the cause is. Use an existing helper (`docs/HELPERS.md`) before writing one. Phone-only changes are gated as `mobile/README.md` says.
3. Run that test and the tests of the same package.
4. Look again on every setup the change can reach. A shared part means TV, phone and tablet. A phone fix must leave the TV unchanged.
5. Lower the baselines if the fix allows it (`--update`), and read the change to be sure no number went up.
6. Update `FINDINGS.md`, add a plain line to `docs/CHANGELOG.md`, and commit. One cause, or one small related group, per commit.

After adding a file or changing a shared helper run `scripts/gen_map.py`; after changing a themed surface run `scripts/gen_theme_surfaces.py`.
Undo a fix that makes another page worse, and look for a better one. After two failed tries, write down what you learned, mark it open and move on, then return to it at the end.

**Finished when** no finding is `open`. Then repeat the walkthrough on the main pages and on everything the fixes touched, because fixes cause new problems. Fix what that finds too.

### Phase 5: Stop them coming back

1. **Touch size:** raise the 24 dp minimum in `assertTapsFit` to 48 dp, measuring the area that takes the tap. Any exception is named in the test with its reason.
2. **Alignment:** add a shared test helper that checks things meant to share an edge or centre are within 1 dp. Use it for page headers, settings rows, and icons beside text.
3. **Remote:** add a shared test helper that presses the D-pad through a page and fails if a control can't be reached, focus is lost or the page can't be left.
4. **Every page, every setup:** add one helper that draws a page in all five setups with long names. Use it first on pages that had findings, then on the rest.
   Add `scripts/check_page_tests.py`, which fails when a route in `Screen.kt` has no page test. Existing gaps go in a baseline that may only shrink.
5. **Pictures:** extend the way `ThemePicturesTest` works to the shared menus, dialogs, tabs, buttons and cards, and to about ten main pages. Use made-up data, a fixed clock and no network.
   Save the pictures on the same system CI uses, since text is drawn slightly differently on others. Never replace a saved picture just to get green: look at it first.
6. **No growing baselines:** CI compares the baseline files with the branch the change goes into, and fails if a count went up.
7. **Shared layouts:** where several findings came from pages building the same layout by hand, move them to one shared part. Don't build parts nothing uses yet.
8. **Written rules:** add section 3's rules to `docs/THEME.md`, one short line in `CLAUDE.md` naming the new checks, and to `.github/PULL_REQUEST_TEMPLATE.md` a place for pictures of each affected setup.
9. **Release pass:** write `docs/UI_RELEASE_CHECK.md`, one page: the main pages on the five setups, plus a real TV and phone. Every bug it finds gets a test.

Prove each new check works: make a deliberate mistake, see it fail, undo the mistake, see it pass. Don't commit the mistake. Add the checks to `ui-checks.yml`.

### Phase 6: Finish

1. Run all the scripts, the full unit suite and a clean build. Install that build and open the main pages on all five setups.
2. Write `docs/ui-audit/REPORT.md`: how many findings by severity and status, what changed, owner decisions, checks added, anything blocked, and what wasn't tested.
3. List what only a real device can show: the feel of a real remote, reaching with one hand, TVs that crop the picture, smoothness, and video playback.
4. Tell the owner which CI jobs to mark as required in the repository's branch settings. Only the owner can do that.

## 6. Working rules

- Never say something is fixed, or passes, without having seen it. Say what you didn't check.
- Never skip, delete or loosen a test, raise a baseline, or add a "theme-check: ok" note just to get green.
- Don't open a pull request, merge, tag, release, or run the release or APK workflows. Push only the `ui-audit` branch, and never force-push.
- Don't change version numbers, signing, accounts, sync data or the server.
- Leave work that isn't yours alone. If there are uncommitted changes at the start, ask the owner first.
- If something is blocked, write it down and do the next thing. Stop only when everything left is blocked or needs the owner.

## 7. The prompt

Start the agent in the repository folder, on the computer with the emulators, and paste this:

```
Carry out docs/UI_AUDIT_PLAN.md from start to finish. Read it, then CLAUDE.md and the files it tells you to read, before doing anything else.

Your job is to find the UI problems in this Android app on TV, phone and tablet, fix them, and add checks that stop them coming back: things that don't match the theme, things that don't line up, controls that are hard to touch, places the TV remote can't reach, things cut off, and inconsistencies between pages.

If docs/ui-audit/PROGRESS.md exists, continue from where it stops. Otherwise start at phase 0.

- Work through the phases in order without stopping for approval between them.
- The rules in section 3 are approved. Fix clear breaches yourself. Put matters of taste and layout changes in DECISIONS.md and keep going.
- You may create the ui-audit branch, commit to it and push it. Don't push any other branch, open a pull request, merge, tag or release.
- Use only the emulators, never a real device, and use the separate audit app ID so the real app isn't replaced.
- Look at the pictures you take. Passing checks alone don't prove a page looks right.
- Keep PROGRESS.md, COVERAGE.md and FINDINGS.md up to date, so another session can take over at any point.
- Don't call anything fixed or passing unless you saw it. Don't skip tests or raise baselines to get green.

Stop only when section 1's "Done means" list is met, or when everything left is blocked or needs me. Then give me a short summary: what you fixed, what needs my decision, what is blocked and what you couldn't test.
```

If it stops early or a new session is needed:

```
Continue docs/UI_AUDIT_PLAN.md from docs/ui-audit/PROGRESS.md. The same rules apply. Check git status and the last few commits first, then do the next unfinished step.
```
