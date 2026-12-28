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
