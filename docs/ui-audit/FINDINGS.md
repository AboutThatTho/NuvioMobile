# UI audit: findings

Pictures are in `build/ui-audit/` on the audit's computer, never in git: `before/<setup>/<name>` was taken before the fix, `<setup>/<name>`
after it. Setups: `tv`, `phone`, `phoneland` (sideways), `tab` (tablet upright), `tabland`. Glass theme, English, normal text unless said.

### UI-001 Shorts player used typed-in colours
- Status: fixed (first commit of `ui-audit`)
- Severity: low
- Seen on: phone
- Page and steps: nuTube > a Short
- Rule broken, with the measurement: colours come from the theme; `check_hardcoded.py` went from 13 to 16 for `ShortsPlayer.kt`, and the code map was stale
- Expected: `NuTubeColors.Shade`
- Cause: `youtube/ShortsPlayer.kt`, that file only
- Also affects: nothing
- Pictures: none, the colours are the same
- Test: `check_hardcoded.py`, now run by CI

### UI-002 Pages drawn smaller also shrank the area that takes a tap
- Status: fixed
- Severity: high
- Seen on: phone upright and sideways, tablet
- Page and steps: Calendar and Sports tabs, Downloads, Live TV sideways, the Home bar sideways, Discover's chips, the phone remote's game rows
- Rule broken, with the measurement: 48 x 48 dp; measured 42 upright, 40 to 42 sideways, 46 on Discover, 39 in the game rows
- Expected: 48 real dp however small the page is drawn
- Cause: shared. A page that provides a smaller `LocalDensity` also shrinks Compose's own 48 dp minimum
- Also affects: 12 files that provide a density
- Pictures: `calendar`, `sports`, `livetv` (nothing moves; only the touch area grows)
- Test: `assertTapsFit` now asks for 48 dp; `MuiCalendarPageTest`, `MuiSportsBarTest` and `MobileTvCompanionTest` failed with it (42, 42, 39) and pass now

### UI-003 Timeline's channel marks squashed to ".."
- Status: fixed
- Severity: medium
- Seen on: phone upright
- Page and steps: Live TV > Timeline
- Rule broken, with the measurement: nothing cut off; "LIVE" and "HD" were drawn as ".." and "..." on every channel
- Expected: the whole mark beside the logo
- Cause: `livetv/ui/LiveTvGuideGrid.kt` `channelColumnWidth`: no room for the mark when only the logo is shown
- Also affects: nothing; the TV and sideways columns are unchanged
- Pictures: `livetv_timeline`
- Test: none; the mark is squashed only by the real column width in a full guide, so it is checked by picture

### UI-004 Settings' scroll arrows lay on the text, and half the sections had none
- Status: fixed
- Severity: medium
- Seen on: TV (lying on text); Live TV, Sports, nuTube, Discover, VPN, Buttons, Music and Account had no arrows
- Page and steps: Settings > Launcher, Layout, Appearance, Live TV
- Rule broken, with the measurement: nothing drawn over text; same job, same look
- Expected: the list fades out before the arrow; every long section has them; a touchscreen has none
- Cause: shared, `ui/screens/settings/SettingsScrollIndicators.kt`
- Also affects: about 24 settings lists
- Pictures: `tv/set2`, `tv/r3`, `tv/r11`
- Test: `PageEdgesTest`, "a settings list is clear of its arrow"

### UI-005 More was not lit while Settings was open
- Status: fixed
- Severity: low
- Seen on: phone and tablet upright
- Page and steps: More > Settings
- Rule broken, with the measurement: the menu shows the page you are on; no button was lit
- Expected: More lit, as on every other page in it
- Cause: `mobile/MobileScaffold.kt`: Settings taken off the menu had no menu route
- Also affects: nothing
- Pictures: `phone/settings`, `phone/s_layout`
- Test: `PageEdgesTest`, "Settings lights More on a phone, even off the menu"

### UI-006 Home scrolled through the clock and battery
- Status: fixed
- Severity: medium
- Seen on: phone upright
- Page and steps: Home, scroll down
- Rule broken, with the measurement: nothing under the status bar; posters and names were drawn behind it at full strength
- Expected: the dark fade a title page already has
- Cause: `mobile/MobileScaffold.kt`: the fade was for title pages only
- Also affects: nothing
- Pictures: `phone/home2`
- Test: none can: Robolectric has no status bar to draw under

### UI-007 Headings started beside their cards, not above them
- Status: fixed
- Severity: low
- Seen on: TV, phone, tablet
- Page and steps: Sports (headings 4 dp in), Calendar (2 dp in: "Coming up", the days, the month's name)
- Rule broken, with the measurement: 1 dp; TV 25 against 21, phone 18.3 against 14.1
- Expected: the same start
- Cause: `livetv/mui/MuiSports.kt` `SectionTitle`; `MuiCalendar.kt`; `MuiCalendarPhone.kt`
- Also affects: every Sports row
- Pictures: `phone/sports`, `phone/calendar`
- Test: `PageEdgesTest`, "a Sports heading starts where its cards do"

### UI-008 Search: the microphone and the tabs started on different lines
- Status: fixed
- Severity: low
- Seen on: TV
- Page and steps: Search
- Rule broken, with the measurement: 1 dp; 56 against 52, and the box ended at 912 against the gear's 912 with room left for the rings
- Expected: 52, where the results start too
- Cause: `ui/screens/search/SearchInputField.kt`: its own margin, and 8 dp round the microphone for the listening rings
- Also affects: sideways the box steps aside for the menu pill, which is right
- Pictures: `tv/search`
- Test: `PageEdgesTest`, "Search on a TV", "Search on a phone"

### UI-009 Setting titles in two styles, and pages named two ways
- Status: fixed
- Severity: low
- Seen on: every setup, English
- Page and steps: Settings; "Layout Settings" on some devices, "Layout" on others
- Rule broken, with the measurement: Title Case setting titles; about 95 were in sentence case
- Expected: Title Case, one name
- Cause: `res/values/*.xml`; `LayoutSettingsScreen.kt`, `PlaybackSettingsScreen.kt`
- Also affects: nothing
- Pictures: `phone/s_layout`, `tv/r3`
- Test: the harness finds "Layout" and "Playback" by name (`SettingsScreenTest`)

### UI-010 A phone's first episode started 16 dp in from the seasons
- Status: fixed
- Severity: medium
- Seen on: phone upright, tablet sideways
- Page and steps: a show's page
- Rule broken, with the measurement: 1 dp; episodes 32 against 16 for the seasons, story and cast; a wide tablet 52 against 48
- Expected: the seasons' edge
- Cause: `ui/screens/detail/EpisodesCard.kt`: the row's margin came from the width of the screen, the tabs' from the kind of device
- Also affects: nothing; the TV is unchanged at 48
- Pictures: `phone/title3`
- Test: `PageEdgesTest`, "episodes on a TV", "on a phone", "on a tablet"

### UI-011 The source list had three left edges
- Status: fixed
- Severity: low
- Seen on: TV, phone, tablet
- Page and steps: a title > Sources
- Rule broken, with the measurement: 1 dp; Filter button and Play Best at 400, the sources at 408 (phone 28.6, 28.2, 36.2)
- Expected: all at the sources' edge
- Cause: `StreamBestPick.kt`, `StreamListFilterMenu.kt`
- Also affects: the player's Sources panel, which uses the same button
- Pictures: `sources`
- Test: `PageEdgesTest`, "the source list's Filter button starts where its cards do"

### UI-012 Account & Profiles had no card
- Status: fixed
- Severity: low
- Seen on: every setup
- Page and steps: Settings > Account & Profiles
- Rule broken, with the measurement: same job, same shared part; every other section sits in `SettingsGroupCard`
- Expected: the card
- Cause: `ui/screens/settings/SharingSettingsContent.kt`
- Also affects: its Copy and Review pages, the same list
- Pictures: `s_account`
- Test: none; a missing card is a look, checked by picture

### UI-013 Buttons drawn under 48 dp
- Status: not a bug (Compose widens what takes the tap to 48 dp, and `assertTapsFit` measures that)
- Severity: low
- Seen on: phone
- Page and steps: See All's arrow (48 x 36) and Back (44), nuTube comments' Close (40) and Send (44)
- Rule broken, with the measurement: none

### UI-014 Continue Watching opened on its last card
- Status: fixed
- Severity: high
- Seen on: TV, after a cold start; not every time
- Page and steps: start the app, press Down from the big picture
- Rule broken, with the measurement: one predictable highlight; the row was scrolled to its fifth card and Down landed on the last
- Expected: the first card
- Cause: `ModernHomeContent.kt`: the first row counts as active while the highlight is on the big picture, so it followed its old first card as more loaded in front
- Also affects: nothing; Classic and Grid scroll back to the start themselves
- Pictures: `tv/poster_menu` (before)
- Test: `ModernHomeIdentityRelocationTest`, "a row the highlight has not been in stays on its first card"

### UI-015 Times ignored Live TV's clock setting
- Status: fixed
- Severity: medium
- Seen on: TV and phone
- Page and steps: Live TV > hold OK on a channel > Channel options
- Rule broken, with the measurement: same information, same look; the menu said 03:00 under a guide saying 3:00 AM
- Expected: the Live TV clock setting
- Cause: `MuiMenus.kt`: 24-hour by default and never told otherwise; six other files asked the device
- Also affects: Multiview, Sports pop-ups, the Home game card, programme info, recordings
- Pictures: `tv/livetv_gear` (before)
- Test: `PageEdgesTest`, "no Live TV page asks the device for its clock"

### UI-016 Music search text unreadable over a bright picture
- Status: fixed
- Severity: medium
- Seen on: phone upright
- Page and steps: More > Music > Search
- Rule broken, with the measurement: contrast 4.5:1; grey words straight on the picture
- Expected: readable over any picture
- Cause: `MusicHero.kt`: the fade at the top was too weak; `NuTubeSearchBox.kt`: the open box was see-through
- Also affects: Music's tabs and round buttons over the same picture
- Pictures: `phone/a` (before)
- Test: none; the picture behind it is different every time, so it is checked by picture

### UI-017 Sports' table stopped short of the page's edge
- Status: fixed
- Severity: low
- Seen on: TV, tablet sideways
- Page and steps: Sports > My Sports
- Rule broken, with the measurement: same page margins; 36 on the right against 21 on the left
- Expected: the margin of the bar above
- Cause: `MuiSports.kt` `topEnd`
- Also affects: the empty day's text
- Pictures: `tv/sports`
- Test: none; the row needs live results, so it is checked by picture

### UI-018 Two styles of words in one place
- Status: fixed
- Severity: low
- Seen on: every setup, English
- Page and steps: a hold on an episode; Sports
- Rule broken, with the measurement: "Mark as watched" over "Mark Season as Watched"; "Live and today" over "Live & Upcoming"
- Expected: one style
- Cause: `res/values`
- Also affects: nothing
- Pictures: `tv/episode_menu`
- Test: none; wording

### UI-019 Long channel names touched the programme beside them
- Status: fixed
- Severity: low
- Seen on: phone upright
- Page and steps: Live TV > On now, "Altitude Sports"
- Rule broken, with the measurement: text that is not its own needs room; 4 dp
- Expected: 8 dp
- Cause: `LiveTvGuidePhoneList.kt`
- Also affects: nothing
- Pictures: `phone/livetv_now2`
- Test: none; a gap, checked by picture

### UI-020 Music's small buttons took taps on 42 dp
- Status: fixed
- Severity: medium
- Seen on: phone, tablet
- Page and steps: Music > tabs, search, player rows
- Rule broken, with the measurement: touch size; 42 dp, as Music draws itself at 7/8
- Expected: 48 dp
- Cause: `LocalDensity provides` without `touchSizeAt` in `MusicControls.kt`, `MusicHero.kt`, `MusicScreen.kt`, `NuvioParts.kt`
- Also affects: nothing now: a test looks for every such place
- Pictures: none; the size of a touch can't be seen
- Test: `PageEdgesTest`; 22 Music tests failed before

### UI-021 Arabic: Home's row titles were at the wrong end
- Status: fixed
- Severity: medium
- Seen on: phone, Arabic
- Page and steps: Home
- Rule broken, with the measurement: right to left must mirror; titles at the left, cards from the right
- Expected: titles over the first card
- Cause: `ModernHomeRows.kt` said left to right
- Also affects: nothing
- Pictures: `phone/` Home in Arabic
- Test: `PageEdgesTest`

### UI-022 Arabic: Sports rows started 28 dp in, and shades lay on the wrong side
- Status: fixed
- Severity: medium
- Seen on: phone and TV, Arabic
- Page and steps: Sports; a title's, a channel's and a game's page
- Rule broken, with the measurement: mirroring; the row's first letters were faded out
- Expected: starts at the margin, shade under the text
- Cause: hard-coded left and right in the fades
- Also affects: 5 pages, all now `StartScrim.kt`
- Pictures: `phone/` Sports in Arabic; the other pages weren't seen in Arabic
- Test: `PageEdgesTest`

### UI-023 Music's label over a picture was hard to read
- Status: fixed
- Severity: medium
- Seen on: phone, tablet
- Page and steps: Music > Home, "RECENTLY PLAYED"
- Rule broken, with the measurement: contrast; 2.4:1 in Glass
- Expected: 4.5:1
- Cause: `MusicTag` gave a see-through card colour another opacity
- Also affects: nothing: a test looks for it
- Pictures: `phone/n0`, `tab/a3`
- Test: `PageEdgesTest`

### UI-024 A search box's button said Save
- Status: fixed
- Severity: low
- Seen on: every setup
- Page and steps: Live TV > Search channels; search logos, guide channels and own backups
- Rule broken, with the measurement: same job, same words
- Expected: Search
- Cause: `MuiTextPrompt` had one label
- Also affects: four places
- Pictures: `tv/` Search channels
- Test: none; wording

### UI-025 Calendar's month ran to the bottom edge of the TV
- Status: fixed
- Severity: medium
- Seen on: TV, tablet sideways
- Page and steps: Calendar > Month, Week
- Rule broken, with the measurement: TVs crop the edge; 0 dp left
- Expected: 28 dp, as at the sides
- Cause: `MuiMonth`, `MuiWeek` filled the page
- Also affects: nothing
- Pictures: `tv/cl_calendar`
- Test: `MuiCalendarPageTest`

### UI-026 A tap on an empty part of the open side menu pressed the page behind it
- Status: fixed
- Severity: high
- Seen on: phone and tablet sideways
- Page and steps: nuTube > open the menu > tap above or beside its names
- Rule broken, with the measurement: no control may be pressed unseen; it started a video
- Expected: nothing happens
- Cause: the menu's panel took no touch, so the phone's tap helper pressed what was there
- Also affects: every page
- Pictures: `pl1`, `pl2` in the audit folder
- Test: `TabletTouchTest`

### UI-027 After turning the tablet, Music's tabs sat above the menu's button
- Status: fixed
- Severity: medium
- Seen on: tablet, phone sideways
- Page and steps: Music upright, then sideways
- Rule broken, with the measurement: lined up; 6 dp too high
- Expected: level
- Cause: `muiTopBarInset` kept the place from before the turn
- Also affects: also: the tabs jumped 8 dp whenever the menu opened
- Pictures: `tabland/b0`
- Test: `MenuPillRoomTest` covers the jump when the menu opens (it failed before: 42 where 32 was right). The turn itself can't be drawn in a test; checked on the emulator

### UI-028 Music's page tests never ran in CI
- Status: fixed
- Severity: medium
- Seen on: CI
- Page and steps: `music-tv/test`
- Rule broken, with the measurement: every page test runs
- Expected: in a group
- Cause: `check_page_tests.py` looked in one folder only
- Also affects: 5 test files
- Pictures: none
- Test: `check_page_tests.py`

### UI-029 The pause page's cast stood to the right of its heading
- Status: fixed (seen on the TV: cast in line with the heading)
- Severity: low
- Seen on: TV
- Page and steps: play a film > pause > wait
- Rule broken, with the measurement: 1 dp; 6 dp off
- Expected: in line
- Cause: `PauseOverlay.kt`: the names are tabs, with room inside them for the highlight
- Also affects: nothing
- Pictures: `tv/` pause page
- Test: none; needs a film playing

### UI-030 Live TV's info bar was unreadable over a bright picture
- Status: fixed in code, not seen: Live TV was left closed (one stream)
- Severity: high
- Seen on: TV
- Page and steps: Live TV > a channel full screen > OK
- Rule broken, with the measurement: contrast 4.5:1; white on a white studio
- Expected: readable over any picture
- Cause: `ModernPlayBar.kt`: the shade started too low and the words had no shadow
- Also affects: nothing
- Pictures: `tv/tvpl_1` (before)
- Test: none; the picture behind it is live

### UI-031 The gear panel cut its first row in half
- Status: fixed (seen on the TV: the panel fades)
- Severity: low
- Seen on: TV
- Page and steps: Home > gear panel > down to its last tiles
- Rule broken, with the measurement: nothing cut off without a fade
- Expected: fades out, as the side menu does
- Cause: `HomeQuickSettings.kt`
- Also affects: nothing
- Pictures: `tv/q3` (before)
- Test: none; a fade, checked by picture

### UI-032 Search over the guide's group list lost its top
- Status: fixed (seen on the TV: Search is whole)
- Severity: medium
- Seen on: TV
- Page and steps: Live TV > guide > Left to the groups
- Rule broken, with the measurement: nothing cut off; a 40 dp button with 6 under it in the 36 dp strip of the times
- Expected: whole
- Cause: `MuiGuide.kt` `GuideGroupColumn`
- Also affects: nothing
- Pictures: `tv/r4` (before)
- Test: none; needs a playlist

### UI-033 Small round buttons too close for a finger
- Status: fixed (seen on the phone: 48 dp each)
- Severity: high
- Seen on: phone sideways
- Page and steps: Downloads or Recordings > a title: Play, Move To, Remove
- Rule broken, with the measurement: 48 dp each; 35 dp from one to the next, Remove among them
- Expected: a finger's room each
- Cause: rows spaced for a TV on pages drawn smaller
- Also affects: Home's bell beside the gear (45); replies under Like in nuTube's comments (34); the lyric under the artist in Music (33); Discover's Make Your Own rows (36)
- Pictures: `phoneland/h2` (before)
- Test: `assertTapsFit` now sees two buttons sharing more than 8 of their 48 dp: `SmallRoundButtonsTest`, `MobileTvCompanionTest`, `MusicUprightTest` and `DiscoverMixOwnTest` failed with it

### UI-034 Long menus cut a row in half under their heading
- Status: fixed in code, not seen on the last build
- Severity: low
- Seen on: every setup
- Page and steps: any menu with more rows than fit
- Rule broken, with the measurement: nothing cut off without a fade; pages and the side menu have one
- Expected: the shared fade
- Cause: `NuvioMenu.kt`, `NuvioDropDown.kt` (shared)
- Also affects: every menu and pick list
- Pictures: page test `en-region`
- Test: saved pictures of the menus

### UI-035 Home's bar was lower than the menu's button
- Status: fixed (seen on the sideways tablet: level with the menu's button)
- Severity: low
- Seen on: tablet sideways
- Page and steps: Home
- Rule broken, with the measurement: lined up; middle at 46 dp against 38
- Expected: level, as on a phone and on every other page
- Cause: `MobileSideways.kt` `homeTopBarTop`: only a phone had its own value
- Also affects: nothing
- Pictures: `tabland/b1`
- Test: `SmallRoundButtonsTest`, "Home's bar is level with a tablet's menu button" (46 before)

### UI-036 Tapping an actor did nothing
- Status: blocked: fixed in code and proven by a test; the page it opens needs a TMDB key, which this build has not
- Severity: high
- Seen on: phone, tablet; screen readers everywhere
- Page and steps: a title > Creator and Cast > a photo
- Rule broken, with the measurement: everything that looks like a button works by touch
- Expected: opens the person's page
- Cause: `CastSection.kt`: the spoken name was set with `clearAndSetSemantics`, which also removes the press
- Also affects: the − and + for opacity in the colour picker (`SettingsPickerDialogs.kt`)
- Pictures: `phone/m0`
- Test: `PageEdgesTest`, "a button given a spoken name keeps its press" finds all three in the old code

### UI-037 Words over the film had no shade
- Status: fixed. Seen readable over a dark picture only (`tv/ag_p1`)
- Severity: medium
- Seen on: TV
- Page and steps: play a film: the age warnings at the start, and the time while seeking
- Rule broken, with the measurement: contrast 4.5:1; white on a white sky
- Expected: the shadow the player's other words have
- Cause: `ParentalGuideOverlay.kt`, `PlayerProgressControls.kt`
- Also affects: nothing
- Pictures: `tv/r0` (before)
- Test: none; the picture behind it is the film

### UI-038 The player's lists were cut off at their ends
- Status: fixed. Seen on the TV: `tv/ag_src`, `ag_src2`, `ag_eps`, `ag_eps3`; on the phone: `phone/q_src`, `q_eps`, `q_aud`. The Audio and Subtitles lists use the same fade but were too short to show it
- Severity: low
- Seen on: TV
- Page and steps: play a film > sound, sources, episodes, subtitles, chapters, speed
- Rule broken, with the measurement: nothing cut off without a fade
- Expected: the shared fade
- Cause: 12 lists in 9 player files
- Also affects: nothing
- Pictures: `tv/r0`, `tv/r1` (before)
- Test: none; a fade, checked by picture

### UI-039 Settings' list was cut off at its foot
- Status: fixed (seen on the sideways tablet: the last row fades)
- Severity: low
- Seen on: tablet sideways
- Page and steps: Launcher Settings > Layout
- Rule broken, with the measurement: as UI-004: a touchscreen has no arrows, so it had no fade either
- Expected: fades out
- Cause: `SettingsScrollIndicators.kt`
- Also affects: every Settings list sideways
- Pictures: `tabland/b3` (before)
- Test: none; checked by picture

### UI-040 Small differences in the player and Search
- Status: fixed. Seen: `tab/v_p5`, `tv/ag_eps`, `tv/ag_aud`
- Severity: low
- Seen on: TV; phone
- Page and steps: the player's Episodes panel; its sound panel; Search
- Rule broken, with the measurement: one look for one job: the season you are on had no outline; "OFF" beside "Off"; the microphone was 48 dp beside a 56 dp box
- Expected: the same
- Cause: `EpisodesSidePanel.kt`, `strings.xml`, `SearchInputField.kt`
- Also affects: nothing
- Pictures: `tv/r1`, `phone/m0` (before)
- Test: none; looks and wording

### UI-041 nuTube was called "Tubenu" in Arabic
- Status: fixed, proven by its test; not seen in the app
- Severity: medium
- Seen on: TV, Arabic; the same words on every setup
- Page and steps: Android set to Arabic > the side menu
- Rule broken, with the measurement: names keep their order in a language read from the right
- Expected: nuTube
- Cause: `NuTubeLabel.kt`: the "nu" is a picture in the text, and a picture has no direction
- Also affects: Hebrew; Settings' section and heading
- Pictures: `tv/c2` (before)
- Test: `NuTubeLabelTest`

### UI-042 Film names showed through a Grid Home heading
- Status: fixed (seen on the TV: the heading is solid)
- Severity: low
- Seen on: TV
- Page and steps: Settings > Layout > Grid View; go down two rows
- Rule broken, with the measurement: text over text: the heading that stays at the top was 95% solid behind its letters
- Expected: solid behind the letters, fading out under them
- Cause: `GridHomeContent.kt` `StickyCategoryHeader`
- Also affects: On Demand's and a collection's pages, which use the same grid
- Pictures: `tv/g2` (before)
- Test: none; a fade, checked by picture

## Looked wrong, but isn't

- More sheet without its blur, or a page still grey: the emulator was busy; it arrives a second later.
- Settings opening on the page used last: Android keeps each tab's place.
- Live TV's group names in the old language after Android's own per-app language switch: they follow after a restart; the app's own language setting refreshes them.
- The VPN settings page is black in pictures: it blocks screenshots on purpose.
- `Comments`, `Like` and `Save` on nuTube, Settings' Live TV tabs and a show's tabs are drawn 43 to 47 dp high: their touch area is 48.
- A message (`NuvioMessage`) reaching the phone's edges in its saved picture: each page gives it its margins.

### UI-043 A title's description was lost on a bright picture
- Status: fixed. Seen: `tv/ag_gap`, `tv/ag_bb` (8:1 and 10:1), and a phone sideways
- Severity: medium
- Seen on: TV
- Page and steps: Home > a title with a white picture (GAP) > OK
- Rule broken, with the measurement: white words need 4.5:1; the ends of the description lines and the last three round buttons had 2.0 to 3.3:1
- Expected: 4.5:1 as far as the words go
- Cause: the shade faded from its very start (`MetaDetailsContent.kt`)
- Also affects: sideways phones and tablets
- Pictures: none
- Test: `TitleShadeTest`

### UI-044 Search's box and tabs didn't start where the results do
- Status: fixed. Seen: `tv/ag_search`, everything starts at x=96
- Severity: low
- Seen on: TV
- Page and steps: Search > type a word
- Rule broken, with the measurement: edges that belong together line up: box and tabs at 52 dp, results at 48 dp. The 52 came from this audit (UI fix `25d5fdd6ed`), when only an empty page had been looked at
- Expected: 48 dp for all
- Cause: `SearchInputField.kt`
- Also affects: the Live TV results
- Pictures: `tv/n4` (before)
- Test: the picture; `PageEdgesTest` covers box against tabs

### UI-045 Settings' list of sections was cut through a name
- Status: fixed. Seen: `phoneland/v_rail`
- Severity: low
- Seen on: phone sideways
- Page and steps: Settings > scroll the list of sections
- Rule broken, with the measurement: nothing cut off without a fade: half of "Content & Addons" and "Integrations" showed at the foot
- Expected: the shared fade
- Cause: the list had none (`SettingsScreen.kt`)
- Also affects: tablet sideways
- Pictures: `phoneland/s_content` (before)
- Test: none; a fade, checked by picture

### UI-046 League Networks was cut off at its foot
- Status: fixed. Seen: `tv/ag_nets`
- Severity: low
- Seen on: TV
- Page and steps: Sports > League Networks
- Rule broken, with the measurement: nothing cut off without a fade
- Expected: the shared fade
- Cause: `MuiLeagueNetworks.kt`
- Also affects: every setup
- Pictures: none
- Test: none; a fade, checked by picture

### UI-047 League tables cut team names beside empty room
- Status: fixed. Seen: `tab/w_tables`
- Severity: medium
- Seen on: tablet upright
- Page and steps: Sports > Tables
- Rule broken, with the measurement: nothing cut off that has room: "UTSA Roadrunn..." with 185 dp empty to the right
- Expected: the table is as wide as the page
- Cause: a width made for phones (`MuiSportsTables.kt`)
- Also affects: nothing
- Pictures: `tab/w_tables` (before)
- Test: `MuiSportsTablesTest`

### UI-048 The Apps page had a plain background
- Status: fixed. Seen: `tabland/v_apps`, `tv/ag_apps`
- Severity: low
- Seen on: all but the upright phone, which has no such page
- Page and steps: Apps
- Rule broken, with the measurement: a page is painted with the theme's `Page` (`docs/THEME.md`); this one was one flat colour
- Expected: the theme's background
- Cause: it had none of its own (`AppsScreen.kt`)
- Also affects: nuTube: see D-14
- Pictures: `tv/n0` (before)
- Test: none; looks, checked by picture

### UI-049 LIVE on a game's card was too dark to read
- Status: fixed. Seen: `tv/ag_live`, about 5.6:1
- Severity: medium
- Seen on: every setup
- Page and steps: Home > Live Sports Now, with a game in play
- Rule broken, with the measurement: words need 4.5:1; dark red on 68% black over a yellow card is about 2:1. The word was also English in every language
- Expected: the app's Live red on a darker pill, in the app's language
- Cause: `MuiKit.kt` `MuiLiveTag`
- Also affects: Sports, Calendar
- Pictures: `tab/w_h1` (before)
- Test: `MuiLiveTagTest`

### UI-050 See All on a phone and tablet
- Status: fixed. Seen: `phone/z_lib`, three to a row as on Home; `tab/z_lib`
- Severity: medium
- Seen on: phone, tablet
- Page and steps: Home > the arrow beside a row's name
- Rule broken, with the measurement: edges: cards started at 12 dp and the heading at 16; the last card ended 24 dp from the right edge. Cut off: the grid ended in a hard line 32 dp above the bottom bar. Theme: one flat colour, not the page's background
- Expected: 16 dp on both sides, posters on to the bottom bar, the theme's background
- Cause: `CatalogSeeAllScreen.kt`: a poster stood at the start of a wider cell
- Also affects: the Library and a collection folder's See All on a phone (the right edge)
- Pictures: `phone/v_all`, `tab/v_all` (before)
- Test: `PhonePosterCellsTest`

### UI-051 Words that stopped with nothing to say there was more
- Status: fixed, proven by its test; not seen in the app
- Severity: low
- Seen on: tablet; the same on a phone
- Page and steps: play an episode > Episodes: "he has a rare form of lung"
- Rule broken, with the measurement: cut text ends with dots. It scrolls under a remote's highlight, which a touchscreen has none of
- Expected: dots while it stands still
- Cause: `FocusScrollingText.kt`
- Also affects: a source's add-on name, the player's loading title, stream details, the end page's button
- Pictures: `tab/v_p5` (before)
- Test: `FocusScrollingTextLinesTest`

### UI-052 Collections didn't fit a phone
- Status: fixed. Seen: `phone/z_col`, `phone/z_ed`
- Severity: medium
- Seen on: phone upright; the background on every setup
- Page and steps: Launcher Settings > Layout > Home Content > Collections, and New Collection
- Rule broken, with the measurement: "Import" touched the heading (0 dp between), "New Collection" broke in two lines, 48 dp margins where a phone has 16, a flat background, and the heading was cut off under Back when scrolled
- Expected: the shared page top (`NuvioPageTop`), 16 dp, the theme's background, a fade
- Cause: TV sizes (`CollectionManagementScreen.kt`, `CollectionEditor*.kt`)
- Also affects: the editor's pickers
- Pictures: `phone/x_col`, `phone/x_ed2` (before)
- Test: none of its own; `NuvioPageTop` has one. Checked by picture

### UI-053 Settings' list ended in a hard line on a phone
- Status: fixed. Seen: `phone/z_hc`
- Severity: low
- Seen on: phone upright
- Page and steps: Launcher Settings > Layout > Home Content
- Rule broken, with the measurement: nothing cut off without a fade: the card's foot was cut 12 dp above the end of its own frame
- Expected: the shared fade, as sideways (UI-039)
- Cause: `SettingsScrollIndicators.kt`
- Also affects: every Settings section
- Pictures: `phone/x_hc` (before)
- Test: none; a fade, checked by picture

### UI-054 "Playing" couldn't be read on the highlighted source
- Status: fixed. Seen: `tv/z_src`
- Severity: medium
- Seen on: TV
- Page and steps: Player > Sources
- Rule broken, with the measurement: 4.5:1 for small words: 1.2:1, blue on blue
- Expected: the solid pill "Last Used" has
- Cause: `StreamComponents.kt`; both use `StreamBadge` now
- Also affects: nothing else found
- Pictures: `tv/ag_src` (before)
- Test: none; both words share one part

### UI-055 Home's clock and weather vanished on a white picture
- Status: fixed. Seen over snow, clouds and white paper: `tv/z_r4`, `z_h3`, `z_h4`; the all-white picture itself is proven by the test
- Severity: medium
- Seen on: TV
- Page and steps: Home > Hidden Gems > a title with a white picture
- Rule broken, with the measurement: 4.5:1: about 1.2:1
- Expected: a soft dark corner behind them
- Cause: only a text shadow; `HomeTopBarShade.kt` is new
- Also affects: nothing else found
- Pictures: `tv/ag_gap0` (before)
- Test: `HomeTopBarShadeTest`

### UI-056 "Press back to exit trailer" was lost on a bright trailer
- Status: fixed. Seen: `tv/q_tr1`, white on the trailer's black edge
- Severity: medium
- Seen on: TV
- Page and steps: a title's page, wait for the trailer
- Rule broken, with the measurement: 4.5:1: about 1.6:1
- Expected: white with the player's shadow
- Cause: `HeroSection.kt`, `SharedTrailerOverlay.kt`
- Also affects: nothing else found
- Pictures: `tv/ag_trailer` (before)
- Test: none: it lies over a moving picture

### UI-057 A later game's guide line was too dark
- Status: fixed. Seen: `tv/z_g1`
- Severity: medium
- Seen on: TV
- Page and steps: Sports > a game > Channels
- Rule broken, with the measurement: 4.5:1: 2.6:1 on the highlighted row, 4.1:1 otherwise
- Expected: the accent, lightened until it reads
- Cause: `guideColor` in `SportsGameParts.kt`
- Also affects: nothing else found
- Pictures: `tv/ag_nets3`, `tv/ag_rem2` (before)
- Test: `HomeTopBarShadeTest`

### UI-058 One button in the Audio panel had no outline
- Status: fixed. Seen: `tv/q_aud`
- Severity: low
- Seen on: TV
- Page and steps: Player > Audio
- Rule broken, with the measurement: one look for one thing: "Night mode" had one, "Persist between sessions" under it none
- Expected: the same outline
- Cause: `AudioSelectionOverlay.kt`
- Also affects: nothing else found
- Pictures: `tv/ag_aud` (before)
- Test: none; a line

### UI-059 Sports' right edge moved between tabs
- Status: fixed. Seen: `tv/z_sp`, `tv/z_nets`
- Severity: low
- Seen on: TV
- Page and steps: Sports > My Sports, All Events, League Networks
- Rule broken, with the measurement: edges line up: 9 dp apart
- Expected: where the clock ends
- Cause: 40 dp in `MuiLeagueNetworks.kt` and `MuiSports.kt`, 28 in My Sports
- Also affects: nothing else found
- Pictures: `tv/ag_sports`, `tv/ag_nets` (before)
- Test: none; checked by picture

### UI-060 The tabs in the player's side panels start right of the heading
- Status: not a bug
- Severity: low
- Seen on: TV
- Page and steps: Player > Sources, Episodes
- Rule broken, with the measurement: edges line up: 4 to 7 dp
- Expected: as it is
- Cause: the tabs line up with the list under them, which keeps room for the highlight
- Also affects: nothing else found
- Pictures: `tv/ag_src` (before)
- Test: none

### UI-061 A black title logo can't be read on Home
- Status: fixed (D-16). Seen: a test on the pixels of dark, white and red logos (`DarkLogosTest`)
- Severity: low
- Seen on: TV
- Page and steps: Home > Hidden Gems > "Tatsuki Fujimoto 17-26"
- Rule broken, with the measurement: 4.5:1: about 1.5:1
- Expected: see D-16
- Cause: the logo itself is black
- Also affects: nothing else found
- Pictures: `tv/ag_gap0` (before)
- Test: none

### UI-062 Downloads had a plain background
- Status: fixed. Seen: `phone/q_dl2`
- Severity: low
- Seen on: phone; the same code on every setup
- Page and steps: More > Downloads
- Rule broken, with the measurement: one look for every page: one flat colour, where Library, Search and Apps have the theme's shading
- Expected: `pageBackground()`
- Cause: `PlaylistDownloadsScreen.kt` painted one colour itself
- Also affects: a show's folder in it
- Pictures: `phone/q_dl` (before)
- Test: none; checked by picture

### UI-063 A message at the bottom of a phone lay behind the TV bar
- Status: fixed. Seen: not in the app: the message did not come up again
- Severity: low
- Seen on: phone
- Page and steps: Home, right after opening, while a guide can't be updated
- Rule broken, with the measurement: nothing hides words: the bar covered the second line and the Retry button
- Expected: the message above the bars
- Cause: `LiveTvLoadingHost.kt` kept 96 dp free, the height of the page buttons alone; the TV bar came with the merge
- Also affects: nothing else found
- Pictures: `phone/n_home` (before)
- Test: none; checked by picture

### UI-064 Music's cards started right of their row's name
- Status: fixed. Seen: `phone/p_mu`
- Severity: low
- Seen on: phone
- Page and steps: Music > Home > Your Playlists
- Rule broken, with the measurement: one left edge: heading 16 dp, cards 23 dp
- Expected: both at `musicEdge()`
- Cause: `MusicCardRow` had 27 dp of its own
- Also affects: nothing else found
- Pictures: `phone/n_music` (before)
- Test: none; checked by picture

### UI-065 Two rows in Sports had the same name
- Status: fixed. Seen: `phone/p_sp`, `tv/p_sp`
- Severity: low
- Seen on: phone, TV
- Page and steps: Sports > My Sports, following one school in football and basketball
- Rule broken, with the measurement: one thing, one name: "Kentucky" twice
- Expected: "Kentucky (NCAAF)" and "Kentucky (NCAAM)"
- Cause: a row is named after its team only; `MyTeamsPage.titleOf` now adds the league
- Also affects: nothing else found
- Pictures: `phone/n_sp` (before)
- Test: `SportsRowsTest`

### UI-066 Capitals in menus were still mixed
- Status: fixed. Seen: `phone/p_cal`
- Severity: low
- Seen on: all
- Page and steps: Calendar's tabs; the sort choices of a source list
- Rule broken, with the measurement: Title Case (D-6): 155 texts left
- Expected: Title Case
- Cause: the same words exist under several names, and the first sweep followed names
- Also affects: nothing else found
- Pictures: `phone/n_cal` (before)
- Test: none; checked by picture

### UI-067 The player's title showed through Related Videos
- Status: fixed. Seen: `tv/q_rel`
- Severity: low
- Seen on: TV
- Page and steps: nuTube > a video > Down to the page of related videos
- Rule broken, with the measurement: readable words: the old title at 14% behind the heading
- Expected: 5%
- Cause: `NuTubeRelatedPage.kt` shade 0.86
- Also affects: nothing else found
- Pictures: `tv/n_r3` (before)
- Test: none; checked by picture

### UI-068 Save looked like a text box
- Status: fixed. Seen: `tv/p_rate`
- Severity: low
- Seen on: TV, phone
- Page and steps: A title > Rate
- Rule broken, with the measurement: a button looks like one: its word stood at the left of a wide pill
- Expected: in the middle
- Cause: a wide `NuvioActionButton` starts its text at the left
- Also affects: nothing else found
- Pictures: `tv/n_t4` (before)
- Test: none; checked by picture

### UI-069 A line where the colour behind a cover ends
- Status: fixed. Seen: `phone/p_ls`, `tab/p_ls`
- Severity: low
- Seen on: all
- Page and steps: Music > Liked Songs
- Rule broken, with the measurement: no edge in a shade: the wash ended in the flat page colour over a page with a gradient
- Expected: the wash runs out into the page
- Cause: `MusicPageBackdrop`
- Also affects: nothing else found
- Pictures: `tab/n_ls`, `tv/n_mu3` (before)
- Test: none; checked by picture

### UI-070 A line where Discover's picture ends
- Status: fixed. Seen: `tab/p_ch`
- Severity: low
- Seen on: phone, tablet upright
- Page and steps: Discover > Channels, before its picture is there
- Rule broken, with the measurement: as UI-069
- Expected: as UI-069
- Cause: `MobileDiscoverBackdrop`
- Also affects: nothing else found
- Pictures: `tab/n_disc` (before)
- Test: none; checked by picture

### UI-071 The open tab of Discover was cut off
- Status: fixed. Seen: `phoneland/p_ch`, `tab/p_ch`
- Severity: low
- Seen on: phone, tablet upright
- Page and steps: Discover, opened on Channels
- Rule broken, with the measurement: the open tab is in view
- Expected: it scrolls into view
- Cause: nothing scrolled the row when the page opened on it
- Also affects: nothing else found
- Pictures: `phoneland/n_ch`, `tab/n_disc` (before)
- Test: none; checked by picture

### UI-072 The names of Discover's buttons touched the tabs under them
- Status: fixed. Seen: not in the app: measured by a page test at the size of a phone held sideways
- Severity: low
- Seen on: phone sideways
- Page and steps: Discover > All
- Rule broken, with the measurement: 8 dp between parts: 2 dp
- Expected: about 14 dp
- Cause: on that height the lines need more room than there is, even with the smallest logo; they now stand closer there, without spare room round them
- Also affects: nothing else found
- Pictures: `phoneland/n_disc`, `phoneland/p_disc` (before)
- Test: `DiscoverPagesTest`

### UI-073 A menu's side lay against the edge of the screen
- Status: fixed. Seen: not in the app; `DropDownMenusTest` checks it
- Severity: low
- Seen on: phone
- Page and steps: Discover > Rate
- Rule broken, with the measurement: the same room on both sides: 0 dp between the menu and the screen's right edge
- Expected: the room it keeps round its button
- Cause: `DropDownPlace.left` only kept a menu from going past the edge
- Also affects: every menu that opens from a button and has to move over to fit
- Pictures: `phone/q_rate` (before)
- Test: `DropDownMenusTest`

### UI-074 One heading in capitals on a video's page
- Status: fixed. Seen: not in the app
- Severity: low
- Seen on: phone
- Page and steps: nuTube > a video with chapters
- Rule broken, with the measurement: one way of doing things: "CHAPTERS" over "Related Videos"
- Expected: "Chapters", the player's own word
- Cause: `nutube_chapters_label`, a second text for the same word; removed
- Also affects: nothing else found
- Pictures: `phone/q_vid` (before)
- Test: none

### UI-075 Every title page closed the app
- Status: fixed. Seen: in the app, on all five
- Severity: high
- Seen on: all
- Page and steps: Library > any title, in a local test build
- Rule broken, with the measurement: the app has to stay open: `VerifyError` in `MetaDetailsContent`
- Expected: the page opens
- Cause: the build's converter (D8 8.13) mixes registers in a function of that size; parts of it moved to `DetailPictures.kt` and `DetailPageParts.kt`. The minified betas were not affected
- Also affects: nothing else: Android refuses no class now
- Pictures: none
- Test: an install is checked for refused classes

### UI-076 A profile's menu and editor
- Status: fixed. Seen: in the app, on the phone and tablets
- Severity: low
- Seen on: all
- Page and steps: Who's watching? > long press > Edit
- Rule broken, with the measurement: menus say what they are for; one kind of button
- Expected: the profile's name under the title; Cancel a normal, centred button; no remote hint without a remote
- Cause: own versions of shared parts
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-077 Clear All took the first highlight
- Status: fixed. Seen: in a page test
- Severity: medium
- Seen on: TV
- Page and steps: Home > bell
- Rule broken, with the measurement: the first highlight is harmless: one press emptied the list
- Expected: the first notification; Title Case; the shared button shape
- Cause: the opening highlight was on the button
- Also affects: nothing else found
- Pictures: none
- Test: `NotificationsDrawerTest`

### UI-078 Wide cards with black bars for Shorts
- Status: fixed. Seen: in the app
- Severity: medium
- Seen on: TV
- Page and steps: nuTube > Shorts
- Rule broken, with the measurement: one card for one thing: upright in rows, wide in the tab
- Expected: upright cards
- Cause: the tab's grid used the video card
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-079 A Short's side under its comments
- Status: fixed. Seen: in the app
- Severity: medium
- Seen on: TV
- Page and steps: a Short > Comments
- Rule broken, with the measurement: nothing covered: the panel lay over the right side
- Expected: the Short moves aside
- Cause: the Short stayed centred
- Also affects: Save to Playlist, the same panel
- Pictures: none
- Test: none

### UI-080 Sentence case in setting names
- Status: fixed. Seen: in the text files, and in Settings
- Severity: low
- Seen on: all
- Page and steps: Settings > Account & Profiles > Choices for Each Setting; Usenet; Music
- Rule broken, with the measurement: Title Case for menus and settings: about 850 names
- Expected: Title Case
- Cause: written before the rule
- Also affects: Discover's answers ("Slow burn") stay: they are choices, not names
- Pictures: none
- Test: none

### UI-081 Music accounts started on the wrong account
- Status: fixed. Seen: in the app
- Severity: low
- Seen on: TV
- Page and steps: Music > account
- Rule broken, with the measurement: the first highlight is harmless: it was on another account
- Expected: the account in use
- Cause: it was always the first row
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-082 A cut label on search results
- Status: fixed. Seen: in the app
- Severity: low
- Seen on: TV
- Page and steps: Search > a Live TV result
- Rule broken, with the measurement: no cut text: "UPCOM..."
- Expected: the whole word
- Cause: too little room on the small picture; the label now shrinks to fit
- Also affects: every language
- Pictures: none
- Test: none

### UI-083 See All stopped short of the foot of the page
- Status: fixed. Seen: in the app
- Severity: low
- Seen on: TV
- Page and steps: Search > See All
- Rule broken, with the measurement: posters run to the edge; the same room on both sides: 48 dp left, 24 dp right, a 24 dp band below
- Expected: no band, 48 dp on both sides
- Cause: padding under the grid
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-084 Add Folder out of line
- Status: fixed. Seen: in the code only
- Severity: low
- Seen on: TV
- Page and steps: Collections > New Collection
- Rule broken, with the measurement: one left edge: 8 dp further right
- Expected: in line
- Cause: padding of its own
- Also affects: the folders' rows
- Pictures: none
- Test: none

### UI-085 Playback Speed filled the screen's height
- Status: fixed. Seen: in the code only
- Severity: low
- Seen on: TV
- Page and steps: a video > Playback Speed
- Rule broken, with the measurement: room round a panel: 0 dp
- Expected: clear of both edges
- Cause: a list without a limit
- Also affects: Disc Titles already had one
- Pictures: none
- Test: none

### UI-086 Sources' Retry had a look of its own
- Status: fixed. Seen: in the code only
- Severity: low
- Seen on: all
- Page and steps: Sources without internet
- Rule broken, with the measurement: one kind of button
- Expected: the shared button
- Cause: an own card
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-087 Settings search closed at once on a sideways phone
- Status: fixed. Seen: in the app
- Severity: high
- Seen on: phone sideways
- Page and steps: quick settings > Launcher Settings > Search Settings
- Rule broken, with the measurement: a tap on a text box opens it: the first section came back instead
- Expected: typing starts
- Cause: the page asked for its own first highlight again after the tap
- Also affects: nothing else found
- Pictures: none
- Test: `SettingsScreenTest`

### UI-088 Guide cells without a programme could not be read
- Status: fixed. Seen: in the code only, since every channel in sight has a guide here
- Severity: medium
- Seen on: phone, tablet
- Page and steps: Live TV > Guide, a channel without a guide
- Rule broken, with the measurement: words must be readable: a see-through colour was made solid
- Expected: readable
- Cause: the shade replaced the colour's own strength
- Also affects: gaps between programmes
- Pictures: none
- Test: none

### UI-089 Pop-ups over a page were see-through
- Status: fixed. Seen: in the app, a score over a channel
- Severity: medium
- Seen on: phone, tablet
- Page and steps: a score or a Live TV message over another page
- Rule broken, with the measurement: words must be readable
- Expected: a solid background
- Cause: the Glass panel has nothing blurred behind it there
- Also affects: both Live TV messages
- Pictures: none
- Test: none

### UI-090 The Notification Access page was squeezed
- Status: fixed. Seen: in the app, on the phone held sideways
- Severity: medium
- Seen on: phone sideways, tablet sideways
- Page and steps: Home > bell
- Rule broken, with the measurement: nothing cut or squeezed
- Expected: the whole page
- Cause: a dialog's standard width
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-091 A list's chosen row was hard to read
- Status: fixed. Seen: in the app, on the TV
- Severity: low
- Seen on: all
- Page and steps: Settings > Appearance > App Language
- Rule broken, with the measurement: words must be readable; a list that goes on fades
- Expected: readable, with a fade
- Cause: accent text on an accent row
- Also affects: every single-choice list in Settings
- Pictures: none
- Test: none

### UI-092 Years ran backwards in Arabic
- Status: fixed. Seen: in the code only
- Severity: low
- Seen on: all
- Page and steps: a show's page in Arabic
- Rule broken, with the measurement: numbers keep their order
- Expected: 2008 - 2013
- Cause: the line took the page's direction
- Also affects: the status chip kept the last language
- Pictures: none
- Test: none

### UI-093 A channel's name lost a bracket
- Status: fixed. Seen: in a test
- Severity: low
- Seen on: all
- Page and steps: a game's channels
- Rule broken, with the measurement: "(1080p)" went without its ")"
- Expected: both or neither
- Cause: the words about quality were taken out one by one
- Also affects: nothing else found
- Pictures: none
- Test: `ChannelNameTagsTest`

### UI-094 Watch Party's keys were cut hard
- Status: fixed. Seen: in the app
- Severity: low
- Seen on: phone sideways
- Page and steps: quick settings > Watch Party
- Rule broken, with the measurement: a list that goes on fades
- Expected: a fade
- Cause: no fade
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-095 German: two untranslated names
- Status: fixed. Seen: in the app, on the TV
- Severity: low
- Seen on: all
- Page and steps: Settings, in German
- Rule broken, with the measurement: one language on a page
- Expected: translated
- Cause: left in English
- Also affects: nothing else found
- Pictures: none
- Test: none

### UI-096 Edit Profile's name box was a thin line
- Status: fixed. Seen: in the app, on the phone and tablets
- Severity: high
- Seen on: phone sideways
- Page and steps: Who's watching? > long press > Edit
- Rule broken, with the measurement: nothing squeezed: the box was 10 dp high and the name could not be read
- Expected: a whole box, and that side scrolls
- Cause: a TV's sizes in 411 dp
- Also affects: Create Profile; `ProfileEditorLayout.kt` now does both
- Pictures: none
- Test: `ProfileEditorPagesTest`

### UI-097 Create Profile had no upright page
- Status: fixed. Seen: in a page test: every profile is in use here
- Severity: high
- Seen on: phone, tablet
- Page and steps: Who's watching? > Add Profile
- Rule broken, with the measurement: nothing squeezed: two TV columns on an upright phone, "Cr..." on its button
- Expected: one column that scrolls, Cancel under the name
- Cause: only Edit Profile had one
- Also affects: nothing else found
- Pictures: none
- Test: `ProfileEditorPagesTest`

### UI-098 The profile name took taps on its line of text only
- Status: fixed. Seen: in a page test
- Severity: medium
- Seen on: phone, tablet
- Page and steps: Edit Profile
- Rule broken, with the measurement: a tap takes 48 dp: 19 dp
- Expected: the whole box
- Cause: the room round the text was outside the text box
- Also affects: the categories stood too close: 16 dp between their lines now
- Pictures: none
- Test: `ProfileEditorPagesTest`

### UI-099 The line under the avatars was squeezed out
- Status: fixed. Seen: in a page test: on the TV that menu was left closed
- Severity: low
- Seen on: TV
- Page and steps: Edit Profile
- Rule broken, with the measurement: nothing cut; room round a panel: 0 dp
- Expected: the avatar's name shows, and the panel keeps clear of the edges
- Cause: the avatars took all the room first
- Also affects: nothing else found
- Pictures: none
- Test: `ProfileEditorPagesTest`

### UI-100 The PIN page's heading slid off the top
- Status: fixed. Seen: in the app, on the phone held sideways
- Severity: medium
- Seen on: phone sideways
- Page and steps: Who's watching? > long press > Set PIN
- Rule broken, with the measurement: nothing cut: 198 dp needed, 150 dp above the keyboard
- Expected: heading, boxes and one line above the keyboard
- Cause: the hidden box that takes the digits was behind the keyboard, so Android slid the page up; the small form was also too tall
- Also affects: Cancel's word was at the left of a wide button: now the usual one
- Pictures: none
- Test: none

### UI-101 Two clocks on one page
- Status: fixed. Seen: in the code only: the test profile has a clock saved from before
- Severity: low
- Seen on: all
- Page and steps: Home in German: 17:59 beside "7:00 PM"
- Rule broken, with the measurement: one way of doing things
- Expected: 24 hours for both
- Cause: Live TV and alerts asked for the system's language, not the app's
- Also affects: the guide and Sports
- Pictures: none
- Test: none

### UI-102 Quick settings cut long names
- Status: fixed. Seen: in the app, on the TV
- Severity: low
- Seen on: all
- Page and steps: the quick settings in German: "Launcher-Einstellu"
- Rule broken, with the measurement: no cut text
- Expected: the whole name, a little smaller
- Cause: a fixed size
- Also affects: every language but English
- Pictures: none
- Test: none

### UI-103 The Live TV player's last names in sentence case
- Status: fixed. Seen: in the app, "On Now" on the phone; the rest in the text files
- Severity: low
- Seen on: all
- Page and steps: a channel in full screen > Audio, Record, Quick Channels; a game's reminder
- Rule broken, with the measurement: Title Case for menus: "Audio sync", "Opens on", "Until I stop it", "Don't switch to it" and about 20 more
- Expected: Title Case
- Cause: written before the rule
- Also affects: "On Now" and "Up Next" everywhere
- Pictures: none
- Test: none

### UI-104 Discover's Channels was empty without internet
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: turn the internet off > Discover > Channels
- Rule broken, with the measurement: no message and no way on: empty tiles only
- Expected: a message and Retry, as other pages
- Cause: a failed look-up counted as an answer
- Test: DiscoverPagesTest, DiscoverReadyTilesTest

### UI-105 Discover's rows on Home kept the old language
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: Settings > Appearance > App Language, then Home
- Rule broken, with the measurement: "Picked for You - Discover" in German; right only after a restart. "- Discover" is the raw type, English in every language
- Expected: the new language at once, no type
- Cause: a reload skips lower rows that are there already; the check for Nuvio's own rows was only on the placeholder
- Test: HomeStartupReviewFixesTest

### UI-106 The small window covered a title page's buttons
- Status: fixed
- Severity: low
- Seen on: phone sideways
- Page and steps: play an episode > small window > the title's page
- Rule broken, with the measurement: two of the round buttons lay under it
- Expected: clear of the row of buttons
- Cause: a TV's share of a much lower screen
- Test: PipSidewaysTest

### UI-107 nuTube comments were cut hard, and a banner ran through the channel's name
- Status: fixed
- Severity: low
- Seen on: phone (banner: sideways)
- Page and steps: a video > Comments, scroll; a channel's page
- Rule broken, with the measurement: a line cut in half under the sort buttons; the banner's own words behind the name and buttons
- Expected: a fade; the banner darker there
- Cause: no fade on the list; the banner's shade was made for a TV
- Test: none

### UI-108 Material's chosen tab stood out little
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: Launcher Theme > Material > Library
- Rule broken, with the measurement: chosen and other tabs nearly the same blue
- Expected: the side menu's colour for the page you are on
- Cause: the tab took the highlight colour of rows
- Test: NuvioSkinTest

### UI-109 On Demand darkened its own edges
- Status: fixed (4273c00053)
- Severity: medium
- Seen on: phone upright and sideways; the shade was the same on every setup
- Page and steps: On Demand > Movies, with a provider that has movies
- Rule broken, with the measurement: same job, same look: 36 dp of shade on both sides and 56 dp at the bottom, over the first poster of each row and the start of each heading. Home has none
- Expected: the rows' shared fade only, as on Home
- Cause: `onDemandEdgeFade` in OnDemandHomeScreen.kt, from before the rows had `pageRowFade`
- Test: none (removed)

### UI-110 Tidy View was taller than the buttons beside it
- Status: fixed (4273c00053)
- Severity: low
- Seen on: TV, phone sideways, tablet
- Page and steps: On Demand, the buttons at the top
- Rule broken, with the measurement: 44 dp beside 40 dp
- Expected: one height
- Cause: the switch in it is taller than a line of text
- Test: OnDemandTopBarOnEveryScreenTest, `the buttons are all the same height`

### UI-111 The big picture started at a hard line under On Demand's buttons
- Status: fixed (4273c00053)
- Severity: low
- Seen on: phone upright
- Page and steps: On Demand > Movies, at the top
- Rule broken, with the measurement: a straight edge across the page; on Home the picture runs up behind the status bar
- Expected: it comes out of the page's colour where a bar is above it
- Cause: MobileHomeHero's shade starts at 45%
- Test: none

### UI-112 An import's progress was shown three times
- Status: fixed (4273c00053)
- Severity: low
- Seen on: phone upright
- Page and steps: Settings > On Demand > Update Movies & Series Now
- Rule broken, with the measurement: the same line under the page's name, beside the spinner and in the row; the spinner stood 12 dp left of the text above it
- Expected: once, in line with the text
- Cause: LiveTvSettingsContent.kt, `LoadingLine`
- Test: none

### UI-113 A phone's big picture slid up over On Demand's buttons
- Status: fixed
- Severity: medium
- Seen on: phone and tablet upright
- Page and steps: On Demand > Movies, scroll down
- Rule broken, with the measurement: the title and its button passed behind the buttons and the status bar
- Expected: it goes under what is above the page
- Cause: ModernHomeContent.kt: the picture was moved by the scroll and not clipped
- Test: none; looked at

### UI-114 On Demand opened on its second group
- Status: fixed
- Severity: medium
- Seen on: TV
- Page and steps: On Demand, with a first group of 400 titles
- Rule broken, with the measurement: the highlight stood on group 02 every time
- Expected: the first group
- Cause: the first group is read slower than the second and was put in above it; OnDemandViewModelHomeRows.kt
- Test: OnDemandHomeViewModelTest, `the page opens with its first group, though a later one is read sooner`

### UI-115 A highlighted Tidy View that is off couldn't be read
- Status: fixed
- Severity: medium
- Seen on: TV
- Page and steps: On Demand, highlight Tidy View
- Rule broken, with the measurement: a dark knob on a dark track on a white button
- Expected: the track follows the text colour
- Cause: NuvioParts.kt, `NuvioSwitch`
- Test: none; looked at

### UI-116 On Demand's See All had a TV's margins on a phone
- Status: fixed
- Severity: medium
- Seen on: phone upright
- Page and steps: On Demand > a group's See All
- Rule broken, with the measurement: 56 dp margins, two wide columns, an empty strip under a cut row; Home's See All has three columns to the bottom
- Expected: as Home's
- Cause: OnDemandSeeAll.kt
- Test: none; looked at

### UI-117 A provider's title page had no Back button
- Status: fixed
- Severity: medium
- Seen on: phone upright and sideways, tablet
- Page and steps: hold a poster, open the provider's page
- Rule broken, with the measurement: no way back but the system gesture
- Expected: the arrow every other page has
- Cause: MuiProviderTitle.kt
- Test: none; looked at

### UI-118 A movie's length was written 01:30:00
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: the provider's title page
- Rule broken, with the measurement: "1h 30m" on every other title page
- Expected: one way
- Cause: MuiProviderTitle.kt, `providerRuntime`
- Test: ProviderRuntimeTest

### UI-119 How many copies a movie has was cut off
- Status: fixed
- Severity: low
- Seen on: TV
- Page and steps: the provider's title page, the button under the title
- Rule broken, with the measurement: the number came last, after a long group name
- Expected: the number before the part that can be cut
- Cause: MuiProviderTitle.kt
- Test: none; looked at

### UI-120 On Demand's buttons stayed over the posters on a sideways tablet
- Status: fixed
- Severity: medium
- Seen on: tablet sideways
- Page and steps: On Demand, scroll down
- Rule broken, with the measurement: on a sideways phone, and on Home, they leave
- Expected: as Home's
- Cause: OnDemandTopBar.kt
- Test: none; looked at

### UI-121 On Demand's buttons stood lower than the other pages'
- Status: fixed
- Severity: low
- Seen on: phone and tablet, both ways
- Page and steps: On Demand beside any other page
- Rule broken, with the measurement: 4 dp upright, 6 dp sideways
- Expected: level
- Cause: OnDemandTopBar.kt
- Test: OnDemandTopBarOnEveryScreenTest's pictures

### UI-122 Tidy View changed the size and order of the buttons
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: On Demand, turn Tidy View on
- Rule broken, with the measurement: smaller text and the switch's parts the other way round
- Expected: the same buttons
- Cause: MuiTidyPage.kt drew its own
- Test: PageMenusTest

### UI-123 Tidy View's cards started 4 dp right of their heading
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: On Demand, Tidy View
- Rule broken, with the measurement: 4 dp
- Expected: one line
- Cause: MuiTidyPage.kt, `muiGlowPadding`
- Test: MuiTidyCardsTest

### UI-124 Turning Tidy View on or off lost the highlight
- Status: fixed
- Severity: medium
- Seen on: TV
- Page and steps: On Demand, OK on Tidy View
- Rule broken, with the measurement: nothing was highlighted until a key was pressed, then another button was
- Expected: it stays on Tidy View
- Cause: each page has its own buttons; OnDemandHomeScreen.kt
- Test: none; looked at

### UI-125 Manage VOD Groups showed a remote's highlight to a finger, and cut its list off
- Status: fixed
- Severity: low
- Seen on: phone and tablet
- Page and steps: On Demand Settings > Manage VOD Groups
- Rule broken, with the measurement: an outlined row nobody chose; the last row was cut in half
- Expected: no highlight by touch; the list fades
- Cause: ManageVodGroupsPanel.kt
- Test: none; looked at

### UI-126 "All playlists"
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: On Demand's playlist button
- Rule broken, with the measurement: a button in sentence case
- Expected: Title Case, as every other label
- Cause: strings_iptv_on_demand.xml
- Test: none

### UI-127 Tidy View's switch couldn't be seen while highlighted
- Status: fixed
- Severity: medium
- Seen on: TV
- Page and steps: On Demand, highlight on Tidy View, switch off
- Rule broken, with the measurement: the switch's track was drawn in white on a white button
- Expected: the switch shows on and off, highlighted or not
- Cause: NuvioSwitch
- Test: none; looked at

### UI-128 In Classic and Grid on a TV the first heading was under the buttons
- Status: fixed
- Severity: medium
- Seen on: TV
- Page and steps: On Demand in Classic or Grid, move down
- Rule broken, with the measurement: the first heading sat behind the buttons at the top
- Expected: it starts below them
- Cause: OnDemandHomeScreen.kt
- Test: `OnDemandFingerScrollTest`: with a remote the headings start under the buttons in Classic, and in Grid

### UI-129 "See all"
- Status: fixed
- Severity: low
- Seen on: all
- Page and steps: On Demand, the end of a group's row
- Rule broken, with the measurement: a button in sentence case
- Expected: Title Case, as every other label
- Cause: strings
- Test: none

### UI-130 After a provider's own movie ended, a page said no add-on knows it
- Status: fixed
- Severity: high
- Seen on: TV
- Page and steps: On Demand, play a movie that isn't matched to a title, let it end
- Rule broken, with the measurement: a title page with "Tried meta addons" and the movie's internal id, under the rating question
- Expected: back to where the movie was opened
- Cause: the player always opened the title's page; OnDemandAfterPlay.kt
- Test: OnDemandAfterPlayTest

### UI-131 The side menu cut off the first button while it was highlighted
- Status: fixed
- Severity: low
- Seen on: TV
- Page and steps: On Demand with the redesign and the side menu showing, highlight on Playlist
- Rule broken, with the measurement: the pages with the redesign are drawn smaller, so their start margin was narrower than other pages' and the button's edge went under the menu
- Expected: the whole highlighted button, as on every other page
- Cause: MuiTopLine.kt, `muiStartMargin`
- Test: MuiStartMarginTest

### UI-132 A failed On Demand update tells only half
- Status: fixed
- Severity: low
- Seen on: TV
- Page and steps: Settings > On Demand > Update Movies & Series Now, while the provider answers with an error or the login has expired
- Rule broken, with the measurement: movies and series both failed, only series are named; an expired login says "Something went wrong."
- Expected: both named, and the login named as the cause. The saved titles stay, as they should
- Cause: OnDemandRepository.kt kept one text per provider; XtreamLoginProblem.kt reads the login's details
- Test: OnDemandFailedImportTest

### UI-133 Turning the phone while typing closed the app
- Status: fixed
- Severity: high
- Seen on: phone
- Page and steps: Search, type something, turn the phone
- Rule broken, with the measurement: the app closed ("Cannot get View because the Modifier node is not currently attached"), every time
- Expected: the page turns and what was typed stays
- Cause: Compose changes a text box's magnifier while the pages move to the other layout; MobileTurnText.kt
- Test: MobileTurnTextTest (what was typed stays); the crash only shows on a phone: 10 turns there, with the box in use on the first

### UI-134 After turning the phone, Search's box can't be tapped
- Status: fixed (Dec 29): after a turn the layout still gave the box its old place, so the box was taken for a button and lost the focus (MobileNoHighlight)
- Severity: medium
- Seen on: phone
- Page and steps: open Search, turn the phone either way, tap the box
- Rule broken, with the measurement: no keyboard and no highlight until the page is opened again; the page's buttons still work. Also in builds from before UI-133
- Expected: the box takes a tap as before the turn
- Cause: not found yet
- Test: none
